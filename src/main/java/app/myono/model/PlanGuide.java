package app.myono.model;

/**
 * The guide that takes a new athlete from their first Home to «Nuovo piano» (28/12, V308). Null on the account means they
 * entered before it existed: they never see it.
 */
public enum PlanGuide {

    /** To be done: the Home opens it, and it has no way out but the plan. */
    FIRST,

    /** It took them to «Nuovo piano» and no plan was made: the Home opens it again, with «Più tardi». */
    AGAIN,

    /** Over: a plan exists, or the athlete put it off. */
    DONE
}
