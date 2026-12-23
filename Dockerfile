# Multi-stage build (spec §14.2).
#
# The layer split matters for deploy speed: dependencies change rarely and
# sit in their own layers, so a code-only change pushes a few MB instead of the
# whole fat jar. Since Spring Boot 4 (18/10) the split is the jar's "tools" mode:
# "layertools" is gone, and the first deploy on Boot 4 stopped at this line.

# Both base images are pinned by digest, not only by tag (scan S-020): a tag can be moved to other
# content after it was reviewed, a digest cannot. The tag stays for whoever reads the line; Docker
# pulls by the digest. Dependabot (docker ecosystem) is meant to propose the next digest when the tag
# moves, but it does not do it reliably: its only proposal for the runtime image, PR #69, was closed by
# Dependabot itself on 2026-10-19 ("up-to-date now"), and none came in the seven weeks after, while the
# tag moved and the image collected high CVEs. Trivy in the CI is what sees it now. PR #241 (29/11) does propose
# the runtime digest, but in one group with a build image on Java 27, so the digest is still taken by hand.
# The build image was read on 2026-09-23 from two independent mirrors of the official images
# (public.ecr.aws and mirror.gcr.io), which gave the same digest - Docker Hub was rate-limiting;
# the runtime image on 2026-12-23, the same way, and from Docker Hub too.

# ---------- build stage ----------
FROM maven:3.10.2-eclipse-temurin-27@sha256:f290c21ed5f807f94c4d9cb4bfd7d73fa2be3b3905ee508130352935eea0e23f AS build
WORKDIR /app

# Copy the POM first so the dependency layer is cached until the POM itself changes.
COPY pom.xml .
# -C on both: a downloaded artifact whose checksum does not match fails the build, instead of the
# default warning that nobody reads. Security audit of September 2026, B-12.
RUN mvn -q -B -C dependency:go-offline

COPY src src
# The three files of the training guide that the build puts in the jar (pom.xml, 20/12 and 21/12): the rest of docs/ stays out.
COPY docs/prodotto/allenamento/CORE.md docs/prodotto/allenamento/MODULO-CORSA.md \
     docs/prodotto/allenamento/MODULO-PALESTRA.md docs/prodotto/allenamento/
RUN mvn -q -B -C package -DskipTests \
    && java -Djarmode=tools -jar target/*.jar extract --layers --launcher --destination extracted

# ---------- runtime stage ----------
# Digest refreshed on 2026-12-23 (image of 2026-12-16, Java 21.0.13.1+2; the one before was of 2026-11-11, 21.0.13+9):
# the one before carried a high CVE with a fix, in glibc (Trivy, in the CI); this one had none on 2026-12-23.
FROM eclipse-temurin:21-jre-jammy@sha256:c49679030e6d840bd2ec87f6f0fe4bef44f788db4b80128c2b09f71563aa1a7f

# Non-root user: a compromised process should not own the filesystem.
RUN useradd -r -u 1001 -m appuser
WORKDIR /app

COPY --from=build --chown=appuser:appuser /app/extracted/dependencies/ ./
COPY --from=build --chown=appuser:appuser /app/extracted/spring-boot-loader/ ./
COPY --from=build --chown=appuser:appuser /app/extracted/snapshot-dependencies/ ./
COPY --from=build --chown=appuser:appuser /app/extracted/application/ ./

# Uploaded .FIT files are written here only while their import runs, and
# deleted when it ends (OPERAZIONI.md 6.2): no volume, because nothing is left
# to keep.
#
# The directory is created and given to appuser here because the application
# runs as uid 1001 and could not write to a root-owned directory.
#
# There is deliberately no VOLUME instruction. Railway rejects the build
# outright - "docker VOLUME at line 33 is not supported, use Railway Volumes" -
# and there is nothing on this path worth a volume.
# (It had a second reader once - compose.yml mounted fit_storage here - and that
# file was deleted on 2026-09-17 with the VPS path.)
RUN mkdir -p /data/fit && chown -R appuser:appuser /data

USER 1001

# ---------- quanta memoria puo' prendersi la JVM ----------
#
# -Xmx ESPLICITO, e non piu' una percentuale del container. La percentuale sembra la scelta giusta -
# "container-aware" - e ha un difetto che e' costato soldi veri: lega l'heap a un numero che si
# cambia altrove. Con MaxRAMPercentage=55 su un container da 8 GB la JVM poteva prendersi 4,4 GB, e
# quando il limite del container e' passato da 8 a 4 GB l'heap si e' dimezzato senza che nessuno
# toccasse una riga. Railway fattura la memoria occupata davvero, quindi quel numero e' la bolletta:
# a meta' mese, con UN utente attivo, 3,96 dollari su 4,14 erano memoria.
#
# Misurato prima di cambiare, non supposto: nelle due ore prima di questa modifica la memoria era
# piatta fra 0,498 e 0,525 GB su 121 campioni, e il minimo a sette giorni (0,45) stava SOTTO il
# valore corrente. Non era una perdita - il pavimento di una perdita sale - era la JVM che si
# allargava fin dove le era concesso.
#
# Perche' qui e non su Railway. Railway decide quanto e' grande la scatola (il limite del container);
# la JVM non legge quel pannello, e senza un -Xmx si prende una percentuale della scatola (il 25% di
# default): allargare il limite allargherebbe l'heap, e la bolletta, senza che nessuno lo decida.
# Qui il numero sta accanto al codice, si cambia con un commit che si vede nel diff, ed e' lo stesso
# in locale, in CI e in produzione.
#
# 1536 MB, dal 23/09 (erano 512, provvisori). Sono i picchi legittimi messi in fila: ~150 MB di
# fondo, ~600 MB per una scheda alimentare di sei foto (S-048: Spring AI copia il base64 in JSON,
# circa dieci volte la dimensione), ~200 MB per una foto profilo da 50 megapixel. Con 512 MB la
# sola scheda di sei foto faceva morire il processo. Di piu' non serve: un heap da 4 GB sposta S-048
# ma non lo chiude - la correzione vera e' ridimensionare le foto prima del modello. Il resto della
# memoria - metaspace, thread, buffer nativi - sta FUORI dall'heap e nessun -Xmx la governa, per
# questo il container va tenuto almeno 0,5-0,8 GB piu' largo: 3 GB (OPERAZIONI.md).
#
# G1PeriodicGCInterval e' il pezzo che conta di piu' qui: questa applicazione e' ferma per la maggior
# parte della giornata, e senza una GC periodica G1 non ha occasione di restituire l'heap al sistema
# operativo. Con cinque minuti, le ore di inattivita' costano quello che consumano.
#
# I due rapporti dicono a G1 di restringere prima: tenere fra il 10 e il 25 per cento di heap libero
# invece del 40/70 di default vuol dire un heap che segue il carico invece di ricordarsi il picco.
#
# ExitOnOutOfMemoryError perche' un heap finito va reso rumoroso: se 1536 MB non bastassero, un
# contenitore che muore e riparte e' molto meglio di un'applicazione viva che non risponde piu'.
#
# Le opzioni stanno nell'ENTRYPOINT in fondo, non in JAVA_TOOL_OPTIONS (scan S-242, 03/10): con la
# variabile la JVM scrive a ogni avvio «Picked up JAVA_TOOL_OPTIONS» su stderr, Railway segna stderr
# come errore, e il pannello degli errori era una riga per deploy (81 in sette giorni, sei vere).
# JDK_JAVA_OPTIONS stampa anche lui. Le opzioni sono le stesse, una per una
# (TheJvmOptionsAreOnTheCommandLineTest).
ENV SPRING_PROFILES_ACTIVE=prod

# Le fotografie caricate non toccano il disco: Tomcat le appoggia in questa directory prima che il
# controller le veda, e /dev/shm e' memoria. La directory la crea l'applicazione all'avvio - un
# tmpfs nasce vuoto a ogni partenza, quindi un mkdir qui non servirebbe a niente. Attenzione alla
# misura: /dev/shm di default e' 64 MB (su Railway 61 liberi), e la richiesta piu' grande ammessa e'
# 48 MB perche' ci stia (S-241) - vedi OPERAZIONI.md. Audit di sicurezza di settembre 2026, M-6.
ENV UPLOAD_TMP_DIR=/dev/shm/myono-uploads

# 8080 = the application, and the one health page with it (/actuator/health). There was a second port for the
# actuator, 9091, until 12/11.
EXPOSE 8080

ENTRYPOINT ["java", "-Xmx1536m", "-XX:+UseG1GC", "-XX:G1PeriodicGCInterval=300000", "-XX:MinHeapFreeRatio=10", "-XX:MaxHeapFreeRatio=25", "-XX:+ExitOnOutOfMemoryError", "org.springframework.boot.loader.launch.JarLauncher"]
