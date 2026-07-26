# Multi-stage build (spec §14.2).
#
# The layertools split matters for deploy speed: dependencies change rarely and
# sit in their own layers, so a code-only change pushes a few MB instead of the
# whole fat jar.

# ---------- build stage ----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app

# Copy the POM first so the dependency layer is cached until the POM itself changes.
COPY pom.xml .
RUN mvn -q -B dependency:go-offline

COPY src src
RUN mvn -q -B package -DskipTests \
    && java -Djarmode=layertools -jar target/*.jar extract

# ---------- runtime stage ----------
FROM eclipse-temurin:21-jre-jammy

# Non-root user: a compromised process should not own the filesystem.
RUN useradd -r -u 1001 -m appuser
WORKDIR /app

COPY --from=build --chown=appuser:appuser /app/dependencies/ ./
COPY --from=build --chown=appuser:appuser /app/spring-boot-loader/ ./
COPY --from=build --chown=appuser:appuser /app/snapshot-dependencies/ ./
COPY --from=build --chown=appuser:appuser /app/application/ ./

# Uploaded .FIT files live on a mounted volume, never inside the image.
#
# The directory is created and given to appuser here so a plain `docker run`
# still works, and so a fresh named volume inherits that ownership - Docker
# copies the image's directory, permissions included, when it first populates
# one. The application runs as uid 1001 and could not write to a root-owned
# mount.
#
# There is deliberately no VOLUME instruction. Railway rejects the build
# outright - "docker VOLUME at line 33 is not supported, use Railway Volumes" -
# and it was never doing any work here: compose.yml mounts fit_storage at this
# path, and Railway mounts its own volume, so the declaration only ever created
# an anonymous volume nobody wanted.
RUN mkdir -p /data/fit && chown -R appuser:appuser /data

USER 1001

# MaxRAMPercentage keeps the JVM container-aware instead of hard-coding -Xmx.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=55 -XX:+UseG1GC"
ENV SPRING_PROFILES_ACTIVE=prod

# 8080 = application, 9091 = management/actuator (never published by the proxy).
EXPOSE 8080 9091

ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
