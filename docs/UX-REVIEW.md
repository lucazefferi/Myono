# UX review — the dashboard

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

## 1. The first screen costs 844 px and answers nothing

What occupies it, measured:

```
@240   53px  h1 "Koræi"            <- the wordmark, again
@299   32px  "Ciao, <name>"
@334  228px  the readiness ring, 100/100
@572   21px  "PRONTO"
@605  160px  explainer
@707  137px  second explainer
@747         the load tiles, cut off by the fold
```

A logo in the header, **the wordmark repeated underneath it**, a greeting, one score, and two
paragraphs explaining the score. No action, nothing about today's training. The ring alone takes
**27 % of the first screen** for a number that reads 100/100 for everybody who has just signed up.

**Fix:** drop the `<h1>` wordmark (the header already carries it), take the ring to ~140 px, move
both explainers inside the `?` that already exists. That is ~350 px recovered, which lifts the load
tiles above the fold — and the tiles are information where the ring is decoration.

## 2. "What do I do today" is missing

The largest finding, and not a matter of style: **none of the seven cards answers the question
somebody opens a training app to ask.** There is what I did (last session, volume), how I am
(readiness, load), what I eat, and my schedules — but not what is next.

This is task #39. Once it exists it goes **directly under the ring**, ahead of everything else.

## 3. The order does not follow decision value

Today: Volume → Last session → Ask → Nutrition → Schedules → Notes → Strava.

"Last session" — the only card about now — lands at 1 900 px, the **third** screen, below a weekly
statistic. Strava, touched once a month, carries the same visual weight as everything else.

**Order to aim for:** Next workout → Last session → Load/readiness → Schedules → Nutrition →
Volume → Notes → Strava.

## 4. The same two blocks, five times each

Going down the page there are **five identical "KORÆI DICE" blocks** and **five identical "Chiedi a
Koræi" inputs**, one per card. Each makes sense alone; in a column they read as noise, and the
repeated input makes the page look like a form.

**Fix:** keep the input collapsed until the advice above it is tapped. Same capability, a fifth of
the vertical cost.

## 5. Empty states cost as much as full ones

The nutrition monitor is **the tallest card on the page at 578 px**, and with no meals logged it
shows `0 / 2701 kcal`, `0 / 366 g`, `0 / 140 g`, `0 / 75 g`, `0 / 2730 ml`. Half a screen of zeros.

**Fix:** at zero meals the card is one line plus the input, and grows when there is something in it.

## 6. One real layout defect

In the gym-schedule card the exercise list sits in a ~150 px column beside the "run this schedule"
button, so names truncate: **"Split squat bul…"**. That two-column split does not fit 390 px. List
full width, button beneath it.

## 7. Tap targets

36 elements under 44 × 44. Most are `<summary>` rows 316 px wide but **18–27 px tall** — a thin
strip, easy to miss with a thumb. The worst offenders:

| Element | Size |
| --- | --- |
| accent swatches | 18 × 18 |
| language links | 16 × 20, 12 × 20 |
| "All" link on the schedules card | 38 × 20 |
| "Close the day" | 132 × 34 |

All of them are `min-height: 44px` and padding, with no change to how anything looks.

---

## Order of work

1. Thin the first screen — duplicate wordmark out, smaller ring, explainers into the `?`
2. Task #39, "next workout", under the ring
3. Reorder the cards by decision value
4. Collapse the "ask" input by default
5. Compact empty states
6. Schedule column full width, and `min-height: 44px` on the targets above

1, 3, 4 and 6 are CSS and templates only — no logic changes.
