# Le schermate del mock mobile

Ogni riga è una schermata di `schermi/`, con la pagina dell'applicazione che ridisegna e cosa cambia.
Le immagini sono in `img/`, con lo stesso nome e `-scuro.jpg` / `-chiaro.jpg`. Com'era la pagina prima
è nell'archivio del 25/09 ([`2026-09-25-pagine-prima-del-mock.md`](../../archivio/2026-09-25-pagine-prima-del-mock.md)).

Quando una pagina passa nel codice, la sua riga lo dice qui, con la data.

| Schermata | Pagina | Cosa cambia |
|---|---|---|
| `01-home` | `/dashboard` | Da quindici riquadri a sei: il timer se c'è un allenamento in corso, la condizione con una frase e il check-up, «Oggi» come elenco, la settimana a sette caselle, quattro numeri, il coach con il suo campo, l'ultima attività. L'invito a completare il profilo è uno e si chiude |
| `06-schede` | `/plans` | Titolo e `+`; le schede come righe, «in corso» come segno; «fattene preparare una» come riga; gli ultimi allenamenti sotto |
| `08-scheda` | `/plans/{id}` | Una riga per esercizio («3 × 8 · recupero 90″», a destra 60 kg) invece di una tabella per esercizio; modifica ed elimina nella penna e nel `⋯`; «Inizia l'allenamento» fermo sopra la barra |
| `27-profilo` | `/profile` | Da modulo lungo tre schermate a righe come le impostazioni del telefono, con il valore a destra: il corpo, come ti alleni, l'app, l'account. «Ricomincia da zero» in rosso, in fondo |
| `27b-profilo-foglio-corpo` | `/profile` | Il foglio che si apre toccando «Peso e altezza»: due valori con − e +, il sesso a pastiglie, Salva fermo in fondo |

*Le altre pagine sono in lavorazione in questo stesso giro.*
