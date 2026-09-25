# Le pagine dell'applicazione prima del mock mobile

> **Archivio — fotografia del 25/09/2026, non aggiornata.** Ogni pagina com'era il giorno in cui è
> stato disegnato il mock mobile, per poterla ritrovare se il mock diventa codice. Lo stato vero è
> l'applicazione; la proposta è in `docs/lavoro/mock-mobile/README.md`.

**Il codice di queste pagine** è il commit `fececa7` di `main`, che la storia tiene per sempre: per
rivedere un template com'era si fa `git show fececa7:src/main/resources/templates/…`, per tornarci si
parte da lì. (Un tag git con un nome, `backup-pagine-2026-09-25`, non si è potuto spingere dalla
sessione che ha scritto questo file: si può aggiungere a mano, sullo stesso commit.) Da quel commit a quando è stato scritto questo file, su `main` sono
cambiati solo i grafici della pagina di un'attività, che nelle fotografie non compaiono (l'attività di
prova non ha tracciato).

**Come sono state fatte.** L'applicazione vera, avviata in locale con il suo database (TimescaleDB),
e un'atleta di prova inventata - Giulia Rossi - riempita a mano: dieci settimane di peso, corse e
sedute di palestra delle ultime quattro, due schede, un allenamento in corso, quattro date (una gara
passata, due future, un intervento), due infortuni, quattro record, tre settimane di sonno e passi dal
telefono, due pasti. Il programma di 12 settimane è stato aperto dal suo modulo, che non chiama il
modello. Chromium a 390 punti, densità 2; ogni pagina in tutti e due i temi, a pagina intera **senza**
la barra in basso (che in uno scatto a pagina intera finirebbe a metà, sopra al contenuto), più il
primo schermo **con** la barra. Accento tiffany.

**Cosa non c'è.** Le risposte del coach (in locale il modello non è configurato, e dove una pagina lo
chiama si vede «Il coach non è disponibile su questa installazione»); Strava (non configurato); i
grafici di un'attività (arrivano solo da un file .FIT). Le due pagine legali sono solo al primo
schermo: sono testo, e il testo è nei template.

| Pagina | Indirizzo | Fotografie |
|---|---|---|
| Home | `/dashboard` | [scuro](2026-09-25-pagine/app-01-home-scuro.jpg) · [chiaro](2026-09-25-pagine/app-01-home-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-01-home-primo-schermo.jpg) |
| Il menu (cassetto) | `menu laterale` | [scuro](2026-09-25-pagine/app-00-menu-scuro.jpg) |
| Check-up giornaliero | `/check-up` | [scuro](2026-09-25-pagine/app-02-check-up-scuro.jpg) · [chiaro](2026-09-25-pagine/app-02-check-up-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-02-check-up-primo-schermo.jpg) |
| Il foglio del check-up, aperto | `/check-up` | [primo schermo, con la barra](2026-09-25-pagine/app-31-foglio-check-up-primo-schermo.jpg) |
| Attività programmate | `/planned` | [scuro](2026-09-25-pagine/app-03-programmate-scuro.jpg) · [chiaro](2026-09-25-pagine/app-03-programmate-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-03-programmate-primo-schermo.jpg) |
| Programma una settimana | `/programmazione` | [scuro](2026-09-25-pagine/app-04-programmazione-scuro.jpg) · [chiaro](2026-09-25-pagine/app-04-programmazione-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-04-programmazione-primo-schermo.jpg) |
| Gare, eventi e obiettivi (senza programma aperto) | `/programma` | [scuro](2026-09-25-pagine/app-05-gare-obiettivi-modulo-scuro.jpg) · [chiaro](2026-09-25-pagine/app-05-gare-obiettivi-modulo-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-05-gare-obiettivi-modulo-primo-schermo.jpg) |
| Il foglio «Aggiungi una gara», aperto | `/programma` | [primo schermo, con la barra](2026-09-25-pagine/app-32-foglio-gara-primo-schermo.jpg) |
| Il programma di 12 settimane, aperto | `/programma` | [scuro](2026-09-25-pagine/app-34-programma-12-settimane-scuro.jpg) · [chiaro](2026-09-25-pagine/app-34-programma-12-settimane-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-34-programma-12-settimane-primo-schermo.jpg) |
| Schede palestra | `/plans` | [scuro](2026-09-25-pagine/app-06-schede-scuro.jpg) · [chiaro](2026-09-25-pagine/app-06-schede-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-06-schede-primo-schermo.jpg) |
| Nuova scheda | `/plans/new` | [scuro](2026-09-25-pagine/app-07-scheda-nuova-scuro.jpg) · [chiaro](2026-09-25-pagine/app-07-scheda-nuova-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-07-scheda-nuova-primo-schermo.jpg) |
| Una scheda | `/plans/{id}` | [scuro](2026-09-25-pagine/app-08-scheda-scuro.jpg) · [chiaro](2026-09-25-pagine/app-08-scheda-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-08-scheda-primo-schermo.jpg) |
| Storico allenamenti | `/sessions` | [scuro](2026-09-25-pagine/app-09-allenamenti-scuro.jpg) · [chiaro](2026-09-25-pagine/app-09-allenamenti-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-09-allenamenti-primo-schermo.jpg) |
| Un allenamento finito | `/sessions/{id}` | [scuro](2026-09-25-pagine/app-10-allenamento-finito-scuro.jpg) · [chiaro](2026-09-25-pagine/app-10-allenamento-finito-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-10-allenamento-finito-primo-schermo.jpg) |
| Un allenamento in corso (il tracker) | `/sessions/{id}` | [scuro](2026-09-25-pagine/app-11-allenamento-in-corso-scuro.jpg) · [chiaro](2026-09-25-pagine/app-11-allenamento-in-corso-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-11-allenamento-in-corso-primo-schermo.jpg) |
| Il foglio «Inserisci attività manualmente», aperto | `/dashboard` | [primo schermo, con la barra](2026-09-25-pagine/app-33-foglio-attivita-manuale-primo-schermo.jpg) |
| Un'attività di corsa | `/activities/{id}` | [scuro](2026-09-25-pagine/app-12-attivita-corsa-scuro.jpg) · [chiaro](2026-09-25-pagine/app-12-attivita-corsa-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-12-attivita-corsa-primo-schermo.jpg) |
| Un'attività di forza | `/activities/{id}` | [scuro](2026-09-25-pagine/app-13-attivita-forza-scuro.jpg) · [chiaro](2026-09-25-pagine/app-13-attivita-forza-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-13-attivita-forza-primo-schermo.jpg) |
| Monitoraggio peso | `/weight` | [scuro](2026-09-25-pagine/app-14-peso-scuro.jpg) · [chiaro](2026-09-25-pagine/app-14-peso-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-14-peso-primo-schermo.jpg) |
| Scheda alimentare | `/diet` | [scuro](2026-09-25-pagine/app-15-alimentazione-scuro.jpg) · [chiaro](2026-09-25-pagine/app-15-alimentazione-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-15-alimentazione-primo-schermo.jpg) |
| Obiettivi | `/goals` | [scuro](2026-09-25-pagine/app-18-obiettivi-scuro.jpg) · [chiaro](2026-09-25-pagine/app-18-obiettivi-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-18-obiettivi-primo-schermo.jpg) |
| Storico gare | `/storico/gare` | [scuro](2026-09-25-pagine/app-19-storico-gare-scuro.jpg) · [chiaro](2026-09-25-pagine/app-19-storico-gare-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-19-storico-gare-primo-schermo.jpg) |
| Storico infortuni | `/storico/infortuni` | [scuro](2026-09-25-pagine/app-20-storico-infortuni-scuro.jpg) · [chiaro](2026-09-25-pagine/app-20-storico-infortuni-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-20-storico-infortuni-primo-schermo.jpg) |
| Record | `/storico/record` | [scuro](2026-09-25-pagine/app-21-storico-record-scuro.jpg) · [chiaro](2026-09-25-pagine/app-21-storico-record-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-21-storico-record-primo-schermo.jpg) |
| Il tuo coach (tono) | `/coach` | [scuro](2026-09-25-pagine/app-22-coach-scuro.jpg) · [chiaro](2026-09-25-pagine/app-22-coach-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-22-coach-primo-schermo.jpg) |
| Chat | `/chat` | [scuro](2026-09-25-pagine/app-23-chat-scuro.jpg) · [chiaro](2026-09-25-pagine/app-23-chat-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-23-chat-primo-schermo.jpg) |
| Note AI | `/memory` | [scuro](2026-09-25-pagine/app-24-memoria-scuro.jpg) · [chiaro](2026-09-25-pagine/app-24-memoria-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-24-memoria-primo-schermo.jpg) |
| Sincronizzazioni | `/connections` | [scuro](2026-09-25-pagine/app-25-collegamenti-scuro.jpg) · [chiaro](2026-09-25-pagine/app-25-collegamenti-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-25-collegamenti-primo-schermo.jpg) |
| Carica file .FIT | `/import` | [scuro](2026-09-25-pagine/app-26-importa-scuro.jpg) · [chiaro](2026-09-25-pagine/app-26-importa-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-26-importa-primo-schermo.jpg) |
| Profilo atleta | `/profile` | [scuro](2026-09-25-pagine/app-27-profilo-scuro.jpg) · [chiaro](2026-09-25-pagine/app-27-profilo-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-27-profilo-primo-schermo.jpg) |
| I tuoi dati e abbonamento | `/privacy` | [scuro](2026-09-25-pagine/app-28-privacy-scuro.jpg) · [chiaro](2026-09-25-pagine/app-28-privacy-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-28-privacy-primo-schermo.jpg) |
| Pagina non trovata | `(404)` | [scuro](2026-09-25-pagine/app-30-non-trovata-scuro.jpg) · [chiaro](2026-09-25-pagine/app-30-non-trovata-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/app-30-non-trovata-primo-schermo.jpg) |
| Vetrina pubblica | `/` | [scuro](2026-09-25-pagine/pub-01-vetrina-scuro.jpg) · [chiaro](2026-09-25-pagine/pub-01-vetrina-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/pub-01-vetrina-primo-schermo.jpg) |
| Accesso | `/login` | [scuro](2026-09-25-pagine/pub-02-accesso-scuro.jpg) · [chiaro](2026-09-25-pagine/pub-02-accesso-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/pub-02-accesso-primo-schermo.jpg) |
| Registrazione | `/register` | [scuro](2026-09-25-pagine/pub-03-registrazione-scuro.jpg) · [chiaro](2026-09-25-pagine/pub-03-registrazione-chiaro.jpg) · [primo schermo, con la barra](2026-09-25-pagine/pub-03-registrazione-primo-schermo.jpg) |
| Informativa privacy (solo il primo schermo: il testo è nel template) | `/privacy-policy` | [primo schermo, con la barra](2026-09-25-pagine/pub-04-privacy-policy-primo-schermo.jpg) |
| Termini (solo il primo schermo) | `/terms` | [primo schermo, con la barra](2026-09-25-pagine/pub-05-termini-primo-schermo.jpg) |
| Onboarding: benvenuto | `/welcome` | [scuro](2026-09-25-pagine/onb-01-scuro.jpg) · [chiaro](2026-09-25-pagine/onb-01-chiaro.jpg) |
| Onboarding: il corpo | `/welcome/body` | [scuro](2026-09-25-pagine/onb-02-body-scuro.jpg) · [chiaro](2026-09-25-pagine/onb-02-body-chiaro.jpg) |
| Onboarding: la forma | `/welcome/shape` | [scuro](2026-09-25-pagine/onb-03-shape-scuro.jpg) · [chiaro](2026-09-25-pagine/onb-03-shape-chiaro.jpg) |
| Onboarding: gli sport | `/welcome/sports` | [scuro](2026-09-25-pagine/onb-04-sports-scuro.jpg) · [chiaro](2026-09-25-pagine/onb-04-sports-chiaro.jpg) |
| Onboarding: gli sport, compilati | `/welcome/sports` | [scuro](2026-09-25-pagine/onb-04b-sports-filled-scuro.jpg) |
| Onboarding: gli obiettivi | `/welcome/goals` | [scuro](2026-09-25-pagine/onb-05-goals-scuro.jpg) · [chiaro](2026-09-25-pagine/onb-05-goals-chiaro.jpg) |
| Onboarding: la palestra | `/welcome/gym` | [scuro](2026-09-25-pagine/onb-06-gym-scuro.jpg) · [chiaro](2026-09-25-pagine/onb-06-gym-chiaro.jpg) |
| Onboarding: il piano | `/welcome/plan` | [scuro](2026-09-25-pagine/onb-07-plan-scuro.jpg) · [chiaro](2026-09-25-pagine/onb-07-plan-chiaro.jpg) |
| Onboarding: le note | `/welcome/notes` | [scuro](2026-09-25-pagine/onb-08-notes-scuro.jpg) · [chiaro](2026-09-25-pagine/onb-08-notes-chiaro.jpg) |
| Onboarding: la foto | `/welcome/photo` | [scuro](2026-09-25-pagine/onb-09-photo-scuro.jpg) · [chiaro](2026-09-25-pagine/onb-09-photo-chiaro.jpg) |
| Onboarding: la sincronizzazione | `/welcome/sync` | [scuro](2026-09-25-pagine/onb-10-sync-scuro.jpg) · [chiaro](2026-09-25-pagine/onb-10-sync-chiaro.jpg) |
| Onboarding: fine | `/welcome/done` | [scuro](2026-09-25-pagine/onb-11-done-scuro.jpg) · [chiaro](2026-09-25-pagine/onb-11-done-chiaro.jpg) |
