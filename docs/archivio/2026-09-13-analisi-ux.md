# UX review — the dashboard

> **Archivio — fotografia del 13/09/2026, non aggiornata.** Misurava la home di quel giorno, che da
> allora è cambiata più volte. Lo stato vero è l'applicazione: le regole dell'interfaccia sono in
> `src/main/resources/CLAUDE.md`, cosa fa il prodotto in `docs/prodotto/SPECIFICA.md`.

Reviewed on the branch that became `main` at the time of writing. Every number below was
**measured against a running instance** in a real browser at 390 × 844 (iPhone, `deviceScaleFactor`
2, touch on), signed in as an athlete with a month of runs, one gym schedule and five notes — not
estimated from the templates. The scripts that produced them are throwaway and live outside the
repository.

Kept because these findings outlive the session that produced them, and because the reasoning
matters more than the list: anybody can reorder cards, the question is which order and why.

---

## Measured

| | |
| --- | --- |
| Page height | **4 572 px = 5,4 screens** (≈ 9,5 on a founder account with more history) |
| Cards | 7, plus the hero |
| First card below the fold | @1 353 px — the **second** screen |
| Tap targets under 44 × 44 | **36** |
| Lowest text contrast | 5,75 : 1 (10,5 px microlabel) — **passes** |
| Horizontal scroll | none |
| Content hidden behind the fixed bar | none (126 px padding against a 68 px bar) |

The foundations are sound and worth stating: contrast, widths and the bottom bar are all correct.
Everything below is **hierarchy**, not execution.

---

## 1. The first screen costs 844 px and answers nothing — **done**

What occupied it, counting only what was actually painted:

```
@240   53px  h1 "Myono"            <- the wordmark, again
@299   32px  "Ciao, <name>"
@334  228px  the readiness ring, 100/100
@572   21px  "PRONTO"  + ?
@611   42px  one sentence
@676   19px  "CARICO DI ALLENAMENTO" + ?
@722         the load tiles, second row cut off by the fold
```

A logo in the header, **the wordmark repeated underneath it**, a greeting and one score. The ring
alone took **27 % of the first screen** for a number that reads 100/100 for everybody who has just
signed up, and the tiles that explain the score were half below the fold.

(A first draft of this review said two explainer paragraphs were on screen as well. They were not —
both already sit behind their `?`. Corrected after measuring visibility rather than geometry.)

**Done:** the `<h1>` wordmark is gone from the hero, the greeting is the page's `h1` in its place,
and the ring is 156 px. Hero **1128 px → 978 px**, and all four load tiles now sit on the first
screen with the ring — which was the point: the score and the figures it is made of belong on
screen together.

## 2. "What do I do today" is missing

The largest finding, and not a matter of style: **none of the seven cards answers the question
somebody opens a training app to ask.** There is what I did (last session, volume), how I am
(readiness, load), what I eat, and my schedules — but not what is next.

This is task #39. Once it exists it goes **directly under the ring**, ahead of everything else.

## 3. The order does not follow decision value — **done**

Today: Volume → Last session → Ask → Nutrition → Schedules → Notes → Strava.

"Last session" — the only card about now — lands at 1 900 px, the **third** screen, below a weekly
statistic. Strava, touched once a month, carries the same visual weight as everything else.

**Done:** last session → schedules → nutrition → volume → coach → notes → sync. "Last session"
moved from 1 900 px to **1 253 px**, the second screen. The hero stays first rather than dropping
below the last session as first sketched: the ring is the page's anchor and the load tiles are its
justification, and those two have to stay together. "Next workout" (#39) goes directly under it
once it exists.

The coach card dropped to seventh deliberately — every card above it already carries its own line
to Myono, and this one is the doorway to the full thread.

## 4. The same two blocks, five times each — **done**

Going down the page there are **five identical "MYONO DICE" blocks** and **five identical "Chiedi a
Myono" inputs**, one per card. Each makes sense alone; in a column they read as noise, and the
repeated input makes the page look like a form.

**Done:** each input is folded into a `<details>` and opens on a tap. The saving is visual weight
rather than pixels — closed, each one is a quiet line with a chevron, so the page carries five lines
instead of five bordered pills each with a filled send button beside it.

## 5. Empty states cost as much as full ones — **done**

The nutrition monitor is **the tallest card on the page at 578 px**, and with no meals logged it
shows `0 / 2701 kcal`, `0 / 366 g`, `0 / 140 g`, `0 / 75 g`, `0 / 2730 ml`. Half a screen of zeros.

**Done, and it turned up something worse than layout.** Before the first meal the four progress
bars are not drawn — the numbers stay, because "0 / 366 g" is the day's budget and worth reading,
while the bars are the progress and there is none yet. The card stays open: it used to collapse
when empty and was deliberately opened because people never tapped it, and that decision stands.

The other half: **"close the day" was offered with nothing logged**, and pressing it spent a
completion to have the coach assess "Eaten: 0 kcal, meals logged today: 0" — a bill for an opinion
about nothing. The button is now offered only when there is something to assess, and still appears
after it has been used so a late meal can be added and the day closed again.

## 6. One real layout defect — **done**

In the gym-schedule card the exercise list sat in a ~150 px column beside the "run this schedule"
button, so names truncated: **"Split squat bul…"**. That two-column split does not fit 390 px.

**Done:** below 520 px the row stacks — list full width, button full width beneath it. The card
grows about 100 px, which is the price of being able to read what the workout is.

## 7. Tap targets — **done**

36 elements under 44 × 44. Most are `<summary>` rows 316 px wide but **18–27 px tall** — a thin
strip, easy to miss with a thumb. The worst offenders:

| Element | Size |
| --- | --- |
| accent swatches | 18 × 18 |
| language links | 16 × 20, 12 × 20 |
| "All" link on the schedules card | 38 × 20 |
| "Close the day" | 132 × 34 |

**Done: 36 → 2.** All of it is `min-height` and padding, with no change to how anything looks; the
accent swatches keep their 18 px dot inside a 44 px box using `background-clip: content-box`, and
the row's gap went to zero because the padding now provides the spacing.

The two left are deliberate: an off-screen checkbox that holds the drawer's state and is not a
target, and "connect an account", an inline link inside a sentence where a 44 px box would break
the line it sits in.

---

## After

| | before | after |
| --- | --- | --- |
| Hero height | 1 128 px | **978 px** |
| Load tiles on the first screen | 2 of 4 | **4 of 4** |
| "Last session" starts at | 1 900 px | **1 253 px** |
| Tap targets under 44 × 44 | 36 | **2** |
| Page height | 4 572 px | 4 810 px |

The page got **238 px longer**, and that is a trade worth making twice: the growth is almost
entirely tap targets reaching 44 px and the schedule card stacking so its exercise names can be
read. A page 5 % longer that stops mis-firing under a thumb is the better page. What matters is not
the total but where things are, and everything worth acting on moved up.

## Still open

- **#39, "next workout"** — the answer to the question people open the app to ask. Nothing here
  substitutes for it; the reordering only cleared the space it goes into.
- The wordmark is duplicated on **every other authenticated page** too — every standalone route
  carries `<h1 class="brand">Myono</h1>` under a header that already shows it. Left alone here
  because on those pages it is the only `h1`, and promoting each page's own heading is a separate,
  wider change.
