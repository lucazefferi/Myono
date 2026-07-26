package app.koraei.dto;

import app.koraei.service.UploadService;

/**
 * One uploaded file, reduced to what the import actually needs.
 *
 * <p>Exists so {@code UploadService} does not take Spring's {@code MultipartFile}. That coupling
 * would tie queueing an import to an HTTP form upload — yet the same pipeline is meant to serve
 * provider webhooks later (spec §16.1), where the bytes arrive from a JSON payload and no
 * {@code MultipartFile} exists to hand over.
 *
 * @param filename the client-supplied name; display metadata only, never used to build a path
 * @param content  the raw bytes
 */
public record UploadedFile(String filename, byte[] content) {
}
