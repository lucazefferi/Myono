package app.myono.model;

/**
 * Where an exercise of the catalogue works, for «Braccio singolo» / «Gamba singola» on the workout (10/12, Davide: «ogni
 * esercizio a database deve venire etichettato se esercizio per gambe, braccia o neutro»). A neutral exercise offers
 * neither box: a plank or a burpee is not done one arm or one leg at a time.
 */
public enum Limb {
    LEGS,
    ARMS,
    NEUTRAL
}
