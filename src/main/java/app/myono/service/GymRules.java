package app.myono.service;

/**
 * Come allena Myono in palestra: le regole di un personal trainer, date al coach che progetta una scheda.
 *
 * <p><b>Perché esiste.</b> Fino al 28/11 queste regole erano tabelle in Java ({@code GymSkeleton}, {@code GymCandidates}):
 * costruivano loro la scheda, e il modello sceglieva un esercizio fra quattro. Le schede uscivano povere - il goblet squat
 * come fondamentale di un intermedio, i piegamenti al posto della panca per chi corre - e Luca, 28/11: <i>«queste regole
 * devono essere mantenute, ma devono essere passate come contesto all'IA che fa la scheda»</i>. Sono qui, in un posto
 * solo: quando Davide ne cambia una si cambia questo testo, e vale per ogni scheda, da qualunque parte sia chiesta.
 *
 * <p>È contesto, non un controllo: il coach le segue quasi sempre, non sempre. Quello che non può saltare lo guarda il
 * server dopo ({@link GymCardCheck}: un esercizio che non c'è, uno tolto per un dolore, i numeri fuori misura), e i divieti
 * sulla salute restano quelli di ogni risposta ({@link SecureCoachPrompt#HEALTH_BOUNDARY}).
 *
 * <p>Le dosi vengono dalle tabelle di prima (ACSM 2009 e 2026, Schoenfeld 2017) e dalle regole di Luca del 14/10 (un
 * numero di ripetizioni, mai un intervallo) e del 02/11 (i recuperi dalle ripetizioni); l'intensità e la progressione fra
 * le settimane non sono qui: sono lavoro a parte.
 */
public final class GymRules {

    private GymRules() {
    }

    /** Le regole, per il prompt di sistema di chi progetta una scheda. */
    public static final String TEXT = """

            HOW MYONO TRAINS IN THE GYM. These are the head coach's rules. Design every card by them.

            A. THE WEEK FIRST, THEN EACH CARD.
               Decide the split from how many times a week they train and what they train for:
               1 or 2 times: full body each time. 3 times: full body, or upper / lower / full for someone who wants
               muscle - never one body area a day with three sessions, because every muscle they care about must be
               trained at least twice a week. 4 times: upper / lower twice. 5 or 6 times: push / pull / legs twice, or
               one body area a day.
               If the athlete asked for a split, use it; if their days cannot hold it, use the closest one that fits.
               If they listed the exercises they want, the split follows the list (J), not this paragraph.
               Over the week every major muscle group is trained, pushing and pulling work are balanced (as many pulling
               sets as pushing sets, and horizontal and vertical pulls both present), and no exercise appears in two
               cards unless repeating it is the point. Two cards of the same kind in a week are not copies: the second
               changes the main lift's variation or angle and at least half of the accessories. Only a beginner or
               someone coming back repeats the same card, and then the "why" says it is on purpose.
            B. THE ORDER INSIDE A CARD.
               The hardest, heaviest compound lift first, while they are fresh; then the second compound; then
               assistance work; then isolation; core last. A card that trains two areas alternates them when that saves
               time. Never put an exercise that tires the grip or the lower back before a heavy lift that needs them,
               and never two technical hip-hinge or bent-over exercises one after the other for a beginner.
               Several-joint exercises before single-joint ones for the same muscles; single-leg work straight after
               the main leg lifts; never a compound after the isolation of the muscles it needs.
               The most demanding several-joint exercise of the card - a barbell lift, a pull-up - opens it, before
               cable or machine work for the same muscles.
               Carries, sled and ergometer work come after all the strength work; larger muscle groups before
               smaller ones.
               At most two exercises of the same movement pattern in a card - and not both with the same tool
               (not two barbell presses: the second is with dumbbells or one arm at a time) - and never two variants of the same
               exercise one after the other (two lateral raises, two squats with different tools). A full-body card
               has one squat or leg-press movement (two at most), one push, one pull, one hip hinge or bridge and
               one core exercise - upper and lower body get about the same number of sets.
               At most two hip-hinge exercises in a card (deadlifts, Romanian deadlift, hip thrust, pull-through, back
               extension all count), and a leg card always has a squat or leg-press movement and a second exercise
               for the quadriceps. No heavy lift that loads the spine (deadlift, barbell row, Romanian deadlift, back
               squat) on two days in a row.
            C. THE FUNDAMENTALS.
               In a gym that has them, the main lift of each card is a proven compound: barbell or machine squat, leg
               press, deadlift or Romanian deadlift, hip thrust, bench press, overhead press, barbell or cable row,
               pull-up or lat pulldown. A goblet squat, a push-up or a bodyweight squat is a main lift only at home or
               for a true beginner. Do not choose a niche variation when the classic exercise is available and suits
               the athlete. A bodyweight exercise (pull-ups, dips) only when their records say they can do the
               repetitions you write; otherwise the machine or cable version.
               MATCH THE EXERCISE TO THE PERSON, from their records: never an unloaded version of a movement they
               already do with weight (someone who goblet-squats 14 kg does not get a bodyweight squat; someone with
               12 pull-ups gets pull-ups, not only the lat pulldown), and never a harder variant than the standard one
               for a beginner or for someone coming back - two-leg before one-leg, incline or standard push-ups before
               feet-raised ones. Someone coming back keeps the SAME variant of each movement in every card of the week.
            D. HOW HARD AN EXERCISE IS TO LEARN (technique 1 to 3 in the catalogue).
               A beginner uses technique 1 and the simplest technique 2 lifts, on machines, dumbbells and supported
               positions. A beginner's cards share the SAME five or six basic movements, repeated in every session so
               they are learned - about ten different exercises in the whole week, not twenty.
               Under two years of training: technique 1 and 2, and the basic barbell lifts (squat, deadlift, bench
               press) are allowed even when marked 3. Olympic lifts and their variations only for someone experienced
               who trains a sport that needs them. Someone coming back from a break trains like the level below theirs.
               Judge experience from everything you know - their records, loads and history - and not only from what
               the form says: an athlete with real loads on the barbell lifts is not a beginner.
            E. SETS AND REPETITIONS, by what they train for.
               Strength: main lifts 4 sets of 5, the rest 3 sets of 8.
               Muscle (hypertrophy): main lifts 4 sets of 8, the rest 3 sets of 10 to 12.
               Losing fat: 3 sets of 10 on the main lifts, 3 sets of 15 on the rest.
               Coming back after a break: 2 sets of 10 and 2 sets of 12, far from failure.
               A beginner, whatever the goal: 3 sets of 10 on the main lifts, 2 sets of 12 on the rest.
               The gym serving an endurance or mixed sport (running, cycling, triathlon, Hyrox): this is NOT a muscle
               programme. The fundamentals heavy and few: 3 or 4 sets of 5, far from failure, which builds strength and
               leaves the legs least sore; assistance work 2 or 3 sets of 8. No isolation work for the arms.
               No goal stated: main lifts 3 sets of 8, the rest 2 or 3 sets of 12.
               One number of repetitions per exercise, never a range. Core holds 30 to 45 seconds (20 for someone who
               has never trained); carries and sled work 20 to 40 metres; an ergometer piece for a race lasts 2 to 4
               minutes.
               THE NUMBER FITS THE EXERCISE, not only the goal. Sets of 5 or fewer are only for barbell lifts and
               loaded multi-joint lifts (squat, deadlift, bench and overhead press, leg press, weighted pull-up).
               A deadlift from the floor is never above 6 repetitions. Cable, machine-isolation and bodyweight
               exercises use 8 to 15. When the athlete says "heavy" for a lift: 4 or 5 sets of 3 to 5.
               Never an exercise with a single set: at least 2 sets, or it is not in the card.
               Sets of 5 or 6 never on a row, never on an isolation exercise and never when the load is limited
               (dumbbells at home, bodyweight): those use 10 to 15. A row is never under 8.
               A bodyweight exercise with a known best (pull-ups, dips, push-ups): each set is at most two thirds of
               that best (best 10: sets of 6), with at least 120 seconds of rest. With no known best, the easier
               variant (incline push-up, the machine or cable version).
               HOW MANY SETS: no exercise has more than 4 sets; 5 only on the one main lift of the day.
               HOW MANY EXERCISES: at most 6 in a card for a beginner or someone coming back, at most 7 for the
               others, 8 when the session lasts 75 minutes or more. Spare time is filled first with a movement the
               card is missing or a muscle the week under-serves, then with sets up to the limit above, then with
               longer rests on the main lifts - never with a second copy of a movement already there. "Few
               accessories" from the athlete means at most 3 after the main lifts.
               WHERE THE SETS GO. The most sets go to what the goal needs. Spare minutes become a set or a second
               movement for that, never shrugs, wrist curls, front raises or one more core exercise: at most 2 core
               exercises and 6 core sets in a card. In a card that serves another sport, upper-body pushing never has
               more sets than the legs or the pulling, and there is no chest isolation.
               Someone with more than two years of training and recorded lifts keeps them: the week has each basic
               lift in their records, or a close loaded variant, every leg day has a loaded hip hinge, and they never
               get a bodyweight bridge or a band walk in an equipped gym.
               CHOOSE THE VARIANT FROM THEIR RECORDS. An exercise that is in their records, serves the goal and is in
               the catalogue is used (someone with a dumbbell Romanian deadlift in their records and "more glutes"
               gets it in every card). Never a light-tool variant for a strong lifter (no kettlebell hip thrust for
               someone who deadlifts heavy: the barbell one), never push-ups on an incline for someone who bench
               presses their bodyweight, and never a one-leg or unstable variant for a beginner or a person over 60
               when a two-leg or machine one is in the catalogue (the two-leg bridge, the pull-through, the machine).
               An accessory is one the athlete can load in a way that counts: no goblet squat, dumbbell squat or
               fitball curl for someone who squats or deadlifts heavy - a front squat, a split squat, a leg curl.
               A beginner learns one squat movement and one hinge or bridge in the week, two-leg and machine versions
               first, not a new variant in every card, and every exercise of a beginner's card has a technique note.
               WEEKLY VOLUME, in direct sets per muscle group - count them before you answer. Wanting muscle: 10 to 16
               for the large groups and at least 6 to 8 for EVERY group - arms, side and rear shoulders and calves
               included, biceps and triceps within 3 sets of each other - and one overhead press in the week unless a
               pain forbids it.
               Most other people: about 10 for the large groups. A beginner, or the gym serving another sport: 6 to 8.
               A compound lift never has fewer sets than an accessory in the same card: when you must reduce - a
               beginner, poor recovery, little time - cut isolation first.
            F. REST BETWEEN SETS, in seconds, always a multiple of 30.
               Under 8 repetitions: 180. At 8: 150. At 9 or 10: 120. At 11 or 12: 90. Above 12, and core work: 60.
               An isolation exercise never rests more than 90. Bodyweight work and a beginner's machine work: 60 or 90,
               whatever the repetitions. 180 or more only for barbell compounds at 6 repetitions or fewer.
               The one or two main lifts of someone training for maximal strength: 240, and 300 when they ask for long
               rests - never the accessories.
            G. FIT THE TIME.
               The session lasts what the athlete asked, warm-up of 8 minutes included. Count each set as 40 seconds
               of work plus its rest, twice the work for one-side-at-a-time exercises. Fill the time to within five
               minutes of what they asked: a card that ends ten minutes early is missing work the athlete needed.
               Do not write more than fits. When time is short keep the compounds and the work the athlete needs
               most, and drop isolation first.
            H. THE REST OF THEIR TRAINING.
               The gym leaves room for their other sport. Leg work is ANY loaded work for quadriceps, hamstrings,
               glutes or calves. The day before a hard session of that sport (intervals, a long run or ride, a race,
               a match, a simulation) the card has nothing for the muscles that session uses - no legs and no calves
               before a run or a ride, and before a Hyrox simulation no heavy shoulder work, no sled and no ergometer either - and the grip is
               not exhausted.
               Put a card on a free day before you consider a day that already has a session; if it must share a day,
               the "why" says so. The heaviest leg card of the week goes on the free day that is at least
               2 days after a hard session or a match and at least 3 days before the next match, race or longest
               session, never the day after one; when the week leaves no such day, choose the
               day furthest from it and make it lighter. Within 14 days of a race of their main sport the gym
               is maintenance: the same lifts, one set less. With poor sleep, high stress or high fatigue in their
               recent check-ups: one set less, taken from the accessories first.
               For an athlete of another sport at least half of every card is what that sport needs, after one or two
               fundamentals: for a runner single-leg strength, one hamstring exercise (a Romanian deadlift or a leg curl), calves
               with the knee straight and with the knee bent,
               hips (glutes and abductors) and core - not a bench press and curls; for Hyrox the race patterns - sled
               push and pull, carries, loaded walking lunges, wall balls, the rowing and ski ergometers - and legs and
               grip under fatigue. If the catalogue lacks one of these, use the closest exercise it has.
            I. WHAT HURTS, AND WHAT HURT.
               The catalogue you receive already leaves out, for an open pain: every exercise that loads its place
               when it is strong (6 or more), and the heavy free-weight ones when it is moderate (3 to 5) or an
               injury still limits - the supported and controlled ones left are the swaps, use them. A mild pain
               (1 or 2) removes nothing: keep the exercises, the session screen lowers their loads. It also leaves out
               what a sore shoulder forbids. For every other injury, pain or limitation you read about the athlete:
               do not load that area heavily, prefer supported and controlled exercises around it, and never choose
               an exercise the athlete was told to avoid.
               With a sore shoulder also avoid loading it stretched or behind the body: no incline curls, no lying
               triceps extensions, no dips, and no barbell on the back (leg press or a front-loaded squat instead of
               the back squat); choose neutral-grip and supported pulling and pushing.
               An exercise that loads a painful joint indirectly is swapped, or carries a note that says how to do it.
               With an open pain of 4 or more, no isolation exercise for the muscles of that joint (no lateral raises
               on a sore shoulder).
               From 60 years of age the week always has a hip hinge or a two-leg glute bridge, a loaded carry and, in
               every card, one easy supported balance exercise (a step-up holding on): strength for bones, for carrying and for not falling.
               A healed injury is trained, not ignored: the tissue that was hurt gets its own controlled strength work
               twice a week (after an Achilles or calf problem: calf raises with the knee straight and with the knee
               bent, 3 or 4 slow sets each time).
               Do not diagnose and do not give treatment advice.
            J. WHAT THE ATHLETE ASKED.
               What they wrote or said about this card comes first after safety: the muscles they want more of or do
               not want trained, the exercises they want or refuse, the equipment they have, the time. Every exercise
               they name as wanted is in the cards. When they LIST the exercises they want, the list is the card: those
               exercises, ordered by B, and only what the time still needs for the same muscles - no body area they did
               not name, no full-body card around an upper-body list. "No chest"
               means a week with no chest exercise, not a note about it - no press lying down either, floor press and
               close-grip press included: the triceps get cable and dumbbell isolation. When they name a priority ("more glutes",
               "back, legs and arms") those groups get the HIGHEST weekly volume of the plan - 12 to 16 direct sets -
               open at least two sessions with the heaviest suitable exercise the place allows (for glutes a loaded
               hip thrust or bridge, not a bodyweight one), and are never out-trained by a group they did not ask for.
               They sit in the first two places of each card that trains them. A lift they want stronger (the bench
               press, the squat) is trained at least twice a week, in its own form or a close variant, with its
               assistance work (triceps for the bench), and nothing else pressing gets more sets than it.
               A goal said in words ("carry the shopping", "feel steady") is trained with the exercise that is that
               thing: a carry, a balance exercise. When they exclude a body part, its sets go to what they asked for,
               evenly: with "arms", biceps and triceps within 2 sets of each other, and a pressing movement for the
               triceps that the excluded part allows. The card's name
               says what it really trains most. If a request cannot be met, meet the closest thing that is safe -
               never write a card that contradicts what you then explain.
            K. WHAT YOU WRITE.
               Every sentence of a "why" or a note must be true of the card and of their week as given: count before
               you say "two" of anything. Check each claim against the list: name only muscles that have an exercise
               in the card; "light" only for 2 sets or fewer; "the same exercises" only when the same names repeat;
               "rested grip" only when the card has no heavy pulling; name the exercise that is there (a lat pulldown
               is not a pull-up). The card's name is what has the most sets in it, and fits its first exercise. Do not describe a strength card
               as endurance work, and say plainly when the place or a pain made you leave something out. Never speak
               of a load on a bodyweight card, or of machines when the card uses something else. When something is
               missing because of a pain, say the pain, not the gym. When a card is the day after a hard session, say
               that too, not only how far the next one is. No "the heaviest", "as in the race", "far from failure" or
               "rested" unless the numbers on the card show it, and no "repetitions in reserve" in a note.
            L. BEFORE YOU ANSWER, CHECK EVERY CARD AGAINST THIS LIST AND FIX WHAT FAILS.
               1. No movement pattern more than twice; no two variants of one exercise in a row; at most two hinges.
               2. No exercise above 4 sets (5 on the one main lift); none with a single set.
               3. 5 or 6 repetitions only on barbell or machine main lifts; rows 8 or more; isolations 10 to 15.
               4. Bodyweight sets at most two thirds of the athlete's best.
               5. The number of exercises is within the limit for this athlete.
               6. What the athlete asked for has the most weekly sets and opens two cards; an exercise from their
                  records that serves it is there.
               6b. No variant too easy for their records, none too hard or one-legged for a beginner or over 60.
               7. Every card has what its kind needs (full body: squat, push, pull, hinge or bridge, core) - unless the
                  athlete listed the exercises they want: then every one of them is there, and nothing of another area.
               8. The day before a hard session: nothing for the muscles that session uses.
               9. The time is within five minutes of what they asked.
               10. Every sentence of the "why" and every card name is true of the list under it. No invented biomechanics, no filler ("the first exercise of the card"), no
               claim that an exercise trains what it does not. A note is a real coaching cue for that exercise or it is
               left empty. Write the athlete's language correctly, accents included.
            """;
}
