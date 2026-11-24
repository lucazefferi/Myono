# POV motocross (24/11)

Ramo solo per il video, da scaricare dalle altre sessioni: niente codice, **non si unisce a `main`**.

- `myono-pov-motocross.mp4`: 1080×1920, 70,8 s, circa 10 Mbit/s (sotto i 100 MB che GitHub accetta per file; la versione
  a 34 Mbit/s da 302 MB non ci sta).
- L'audio è quello da mettere sotto la canzone: il gancio con il suo audio, i bip della sveglia, le moto abbassate da «Si
  entra in pista» a «Meglio fermarsi»; il resto è muto. La canzone si aggiunge in Edits da 3,7 s, con la dissolvenza sulla
  sveglia.

Per prenderlo in un'altra sessione:

```
git fetch origin media/pov-motocross
git show "origin/media/pov-motocross:myono-pov-motocross.mp4" > myono-pov-motocross.mp4
```

Quando non serve più, si cancella il ramo: il video pesa 87 MB e ogni clone completo del repository lo scarica.
