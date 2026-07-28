package app.koraei.dto;

/**
 * One photograph of a gym schedule, on its way to the model and nowhere else.
 *
 * <p>Exists so {@code ScheduleVisionService} does not take Spring's {@code MultipartFile}: reading
 * a schedule is not inherently an HTTP form upload, and the service should stay usable from
 * anywhere the bytes come from.
 *
 * <p><b>Never stored.</b> Instances live for the length of one request — no file on disk, no
 * column, no import job. The feature is a scan; a scan has no reason to keep the paper.
 *
 * @param contentType what the client declared; checked against an allow-list before anything is
 *                    sent, because it decides how the image is labelled to the provider
 * @param content     the raw bytes
 */
public record SchedulePhoto(String contentType, byte[] content) {
}
