package app.myono.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.myono.dto.DashboardSummary;

/**
 * Il riepilogo della Home per le prove della chat: c'è sempre, come in {@link DashboardService#summaryFor}, e qui è
 * vuoto. Un {@code mock(DashboardService.class)} nudo dà null, e dal 13/11 (SpotBugs, il controllo del null tolto da
 * {@code ChatService.ask}) la risposta finiva nel {@code catch}: le prove restavano verdi sulla strada dell'errore.
 */
final class AnEmptyHome {

    private AnEmptyHome() {
    }

    static DashboardService dashboard() {
        DashboardService dashboard = mock(DashboardService.class);
        when(dashboard.summaryFor(any())).thenReturn(mock(DashboardSummary.class));
        return dashboard;
    }
}
