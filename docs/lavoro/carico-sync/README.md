# Il banco di carico della sincronizzazione del telefono (10/12)

Fino a 999 atleti finti che entrano una volta e poi sincronizzano tutti nello stesso istante, come telefoni veri: il contesto,
i passi, il sonno e il battito, con il nuovo tentativo dopo un «occupato» (503). Risultati e perché: `docs/DECISIONI.md`
2026-12-10 (6).

1. Gli atleti: `atleti.sql` sul database locale, con la password che si vuole al posto di `HASH_DELLA_PASSWORD`
   (un hash BCrypt con il prefisso `{bcrypt}`). Sono `carico-NNN@example.com`, con i consensi della salute.
2. L'app locale con la salute accesa e i limiti d'accesso alzati, solo per il banco: tutti gli atleti arrivano da questa
   macchina. `--app.health.enabled=true --app.ratelimit.login-per-minute-per-ip=100000
   --app.ratelimit.login-per-minute-per-ip-email=1000 --app.request-budget.refuse=false`. L'accesso entra da un indirizzo
   locale per atleta (`127.0.x.y`): il limite fisso dei tentativi per rete resta acceso.
3. `BANCO_PASSWORD=... node banco.mjs 999 prova` (le sessioni restano in `sessions.json`; un'app riavviata le perde: si
   cancella il file). Fra due giri un minuto di pausa, o scatta il limite di 12 richieste al minuto per atleta.
