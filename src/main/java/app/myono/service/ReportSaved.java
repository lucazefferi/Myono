package app.myono.service;

import java.util.UUID;

/**
 * Un referto e' stato salvato, corretto o tolto (20/11): il consiglio della carta «Oggi» si riscrive, con il referto dentro
 * ({@link DashboardCommentService#onAReportSaved}). Luca: <i>«Ogni caricamento di un referto deve triggerare [...] una
 * eventuale nuovo commento in home»</i>.
 */
public record ReportSaved(UUID userId) {
}
