package app.koraei.dto;

import java.time.Instant;

/**
 * A stored profile picture on its way back out to the browser.
 *
 * @param contentType always what this application wrote, never what was uploaded
 * @param bytes       the encoded image
 * @param updatedAt   when it was last replaced, which is what the ETag is built from
 */
public record ProfilePhoto(String contentType, byte[] bytes, Instant updatedAt) {

    /**
     * A validator for the browser's cache.
     *
     * <p>The picture is drawn on every page, so serving the bytes again on every page would be
     * silly; but caching it by URL alone would show the old face until the browser felt like
     * asking. The instant it was replaced settles both: unchanged means a 304 with no body,
     * changed means a different tag and one fetch.
     */
    public String etag() {
        return "\"" + updatedAt.toEpochMilli() + "\"";
    }
}
