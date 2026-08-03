package app.koraei.dto;

/**
 * One image the athlete sent, on its way to the model and nowhere else.
 *
 * <p>Exists so the services that read images do not take Spring's {@code MultipartFile}: reading a
 * schedule, estimating a plate of food or interpreting a screenshot is not inherently an HTTP form
 * upload, and those services should stay usable from anywhere the bytes come from.
 *
 * <p>It was called {@code SchedulePhoto}, and by the time four features shared it the name was
 * describing one of them. A type named after its first caller is a type the fifth caller either
 * duplicates or uses while wondering what a screenshot has to do with a gym schedule.
 *
 * <p><b>Never stored.</b> Instances live for the length of one request — no file on disk, no
 * column, no import job. The feature is a scan; a scan has no reason to keep the paper.
 *
 * @param contentType what the client declared; checked against an allow-list before anything is
 *                    sent, because it decides how the image is labelled to the provider
 * @param content     the raw bytes
 */
public record UploadedImage(String contentType, byte[] content) {
}
