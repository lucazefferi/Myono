# Il messaggio per i tester, al primo accesso

> **Fatto il 07/11** sul ramo `messaggio-tester-card`, a quattro card con l'NDA per prima, la tabella `agreements` (V214, al
> posto della V203 qui sotto) e le scelte di Luca del 07/11 (WhatsApp, `#betatester`, niente fine del test né offerta, firma
> «Il team di Hybrx»): `docs/DECISIONI.md` 2026-11-07 (11). Quello che segue è il materiale da cui è partito.

Materiale per la sessione che lo implementa (Davide, 07/11: *«il testo completo e gli screen della schermata di accesso con
spiegazione di cosa deve fare il tester, così lo implemento con un'altra sessione»*).

**Cosa va fatto** è in `docs/lavoro/DA-FARE.md`, §67 e §67b: le card una alla volta con «Accetta e continua», le frecce per
rileggere, la spunta finale con data e ora, e il messaggio prima dell'onboarding. Quella è la spiegazione da seguire.

**Da dove ripartire**: il ramo `messaggio-tester` ha una prima versione funzionante (una pagina sola con una spunta), fuori da
`main` per decisione di Luca (04/11). Il codice è lì: `UserAccount`, `UserService`, `OnboardingGate`, il template
`user/tester-welcome.html` (copiato qui accanto come `tester-welcome.html.txt`), le chiavi `tester.*`, la prova `TheTesterMessageTest`. **La sua
migrazione è `V203`, numero già usato su `main`**: va rinumerata dopo l'ultima di `main`.

## Le catture

- `mock-390.png`, `mock-360.png`: il mock approvato, disegnato nell'app con i suoi stili (04/11).
- `prima-versione-390.png`: la versione del ramo, a pagina intera.
- `spunta-390.png`: il fondo della versione del ramo, con la spunta e «Entra in Hybrx».

## Il testo completo (italiano, dalle chiavi `tester.*` del ramo)

- `tester.title`: Il test di Hybrx
- `tester.eyebrow`: Test di Hybrx
- `tester.heading`: Benvenuto nel test 👋
- `tester.intro`: Grazie per provare Hybrx prima di tutti. Hybrx è un coach che ogni mattina guarda come stai e sistema i tuoi allenamenti della settimana, per allenarti con continuità senza esagerare.
- `tester.daily`: Ogni giorno, 2 minuti
- `tester.daily.1`: Al mattino fai il check-up
- `tester.daily.1.how`: Come hai dormito, energia, dolori: 30 secondi.
- `tester.daily.2`: Guarda il controllo del mattino
- `tester.daily.2.how`: Se ti propone un cambio, scegli «Applica» o «Lascia com'è».
- `tester.daily.3`: Allenati come sempre e registra
- `tester.daily.3.how`: Collega Apple Salute o Health Connect, esegui una scheda o una corsa dall'app, o scrivila a mano.
- `tester.daily.4`: Un dolore? Dillo al coach in chat
- `tester.daily.4.how`: Ti propone come adattare la settimana.
- `tester.try`: Prova almeno una volta
- `tester.try.1`: Creare una scheda e allenarti con quella
- `tester.try.2`: Caricare la foto di una scheda o di un pasto
- `tester.try.3`: Chiedere al coach di riorganizzare la settimana: «giovedì non posso, sabato ho poco tempo»
- `tester.try.4`: Condividere un allenamento nelle storie
- `tester.report`: Cosa segnalarci
- `tester.report.1`: Qualcosa non funziona:
- `tester.report.1.how`: uno screenshot, cosa stavi facendo, cosa ti aspettavi.
- `tester.report.2`: Il coach dice una cosa strana:
- `tester.report.2.how`: lo screenshot della risposta.
- `tester.report.3`: Non sei d'accordo con una proposta del mattino:
- `tester.report.3.how`: dicci perché. È la segnalazione più preziosa.
- `tester.report.4`: Qualcosa non si capisce:
- `tester.report.4.how`: anche questo è un difetto.
- `tester.report.where`: Scrivici su {0}.
- `tester.share`: Condividi i tuoi allenamenti 📸
- `tester.share.how`: Dopo un allenamento tocca «Condividi»: Hybrx prepara l'immagine per le storie.
- `tester.share.tag`: Pubblicala su Instagram taggando {0}: le ricondivideremo.
- `tester.share.tagAndHash`: Pubblicala su Instagram taggando {0} con {1}: le ricondivideremo.
- `tester.know`: Da sapere
- `tester.know.ends`: Il test dura fino al {0}. Alla fine avrai un'offerta riservata per i primi iscritti.
- `tester.know.doctor`: Hybrx non fa diagnosi e non sostituisce il medico: per un dolore che non passa, rivolgiti a un professionista.
- `tester.know.data`: I tuoi dati restano tuoi, e puoi cancellarli quando vuoi dal profilo.
- `tester.bye`: Buon allenamento!
- `tester.accept`: Ho letto e accetto le condizioni
- `tester.accept.missing`: Spunta la casella per entrare.
- `tester.go`: Entra in Hybrx
- `tester.accepted`: Hai accettato il {0}.
- `tester.back`: Torna a Hybrx

Le stesse chiavi in inglese sono in `src/main/resources/messages.properties` sul ramo `messaggio-tester`.
