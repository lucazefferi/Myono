package app.hybrx.service;

/**
 * The second check switched off, for the tests that build a surface by hand and are about something
 * else. A mock would answer null, which reads as "withhold everything"; this answers what the
 * application does with {@code AI_SECOND_CHECK_ENABLED=false}: the rules alone.
 * {@link SecondCheckTest} is where the check itself is tested.
 */
final class SecondChecks {

    private SecondChecks() {
    }

    static SecondCheck off() {
        return new SecondCheck(new CoachClient(null, null), null, new CoachTopicPolicy(), false);
    }

    /**
     * The food rewrite with no model behind it: it rewrites nothing, so an answer that crosses is withheld as
     * it was before 02/10. {@link FoodRewriteTest} is where the rewrite itself is tested.
     */
    static FoodRewrite noRewrite() {
        return new FoodRewrite(new CoachClient(null, null), null, new CoachTopicPolicy(), off());
    }
}
