package app.myono.service;

/**
 * The two questions about a photograph that can be answered before it is read, asked from outside
 * this package.
 *
 * <p>{@link AiPhotoRules} holds the ceiling and the list of accepted types, and stays
 * package-private on purpose: it is how the services that talk to a model agree with each other, not
 * an API. But the intake that decides whether to copy an upload into the heap runs in the web layer,
 * and the alternative to this class was writing the ceiling out a second time next door — which is
 * how two files start disagreeing about what an image is.
 *
 * <p>No web types here, deliberately: a size in bytes and a content type as a string. Everything
 * that knows what a {@code MultipartFile} is lives in the controller package, and the architecture
 * test enforces it.
 */
public final class PhotoLimits {

    private PhotoLimits() {
    }

    /** The most one photograph may weigh; past it the file is not what it claims to be. */
    public static long maxBytesPerImage() {
        return AiPhotoRules.MAX_IMAGE_BYTES;
    }

    /**
     * The most one request may hold in the heap across every part it carries.
     *
     * <p>Four photographs at the per-file ceiling, 40 MiB. It was six, 60 MiB, and the request that
     * carried them did not fit where Tomcat puts it: Railway's {@code /dev/shm} has 61 MB free, the
     * servlet limit was 64 MB, and a full spool answered 500 (scan S-241). The servlet limit is now
     * 48 MB, and this stays under it so that the athlete reads our "too large" and not the
     * container's. A diet sheet of six pages ({@code DietVisionService.MAX_PAGES}) and a schedule of
     * ten ({@link ScheduleVisionService#MAX_PHOTOS}) still fit when the pages average under 6.6 and
     * 4 MB - screenshots and phone photographs do. The per-file limit alone does not bound a request,
     * because nothing stops somebody attaching forty files each just under it.
     */
    public static long maxBytesPerRequest() {
        return 4 * AiPhotoRules.MAX_IMAGE_BYTES;
    }

    /** Whether this is a type we are prepared to read at all. */
    public static boolean accepts(String contentType) {
        return AiPhotoRules.mimeTypeOf(contentType) != null;
    }
}
