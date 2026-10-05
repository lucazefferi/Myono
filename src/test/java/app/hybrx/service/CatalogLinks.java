package app.hybrx.service;

import java.util.List;

/** Il collegamento al catalogo per le prove che non lo guardano: un catalogo vuoto, che non collega niente. */
public final class CatalogLinks {

    public static final CatalogLink NO_CATALOG = new CatalogLink(ExerciseCatalog.of(List.of()));

    /** I simili di «Sostituisci» sullo stesso catalogo vuoto: nessuno. */
    public static final GymCandidates NO_SWAPS = new GymCandidates(ExerciseCatalog.of(List.of()));

    private CatalogLinks() {
    }
}
