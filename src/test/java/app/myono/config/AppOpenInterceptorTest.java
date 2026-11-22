package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import app.myono.service.AppOpens;

/**
 * Quale richiesta è una pagina intera, per le aperture dell'app (V246): un GET aperto dal browser come documento - non
 * uno scambio di htmx, non una pagina preparata in sottofondo, non lo script - e da dove arriva.
 */
class AppOpenInterceptorTest {

    private static MockHttpServletRequest get() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/dashboard");
        request.addHeader("Accept", "text/html,application/xhtml+xml");
        return request;
    }

    @Test
    @DisplayName("una pagina aperta dal browser sì; uno scambio, una pagina preparata, lo script e un POST no")
    void onlyAWholePageIsAPage() {
        assertThat(AppOpenInterceptor.isAPage(get())).isTrue();
        MockHttpServletRequest document = get();
        document.addHeader("Sec-Fetch-Dest", "document");
        assertThat(AppOpenInterceptor.isAPage(document)).isTrue();

        MockHttpServletRequest swap = get();
        swap.addHeader("HX-Request", "true");
        assertThat(AppOpenInterceptor.isAPage(swap)).isFalse();
        MockHttpServletRequest ahead = get();
        ahead.addHeader("X-Myono-Ahead", "1");
        assertThat(AppOpenInterceptor.isAPage(ahead)).as("guardarla non è aprirla").isFalse();
        MockHttpServletRequest script = get();
        script.addHeader("Sec-Fetch-Dest", "empty");
        assertThat(AppOpenInterceptor.isAPage(script)).isFalse();
        MockHttpServletRequest post = new MockHttpServletRequest("POST", "/dashboard");
        post.addHeader("Accept", "text/html");
        assertThat(AppOpenInterceptor.isAPage(post)).isFalse();
        assertThat(AppOpenInterceptor.isAPage(new MockHttpServletRequest("GET", "/profile/photo"))).isFalse();
    }

    @Test
    @DisplayName("l'app su iPhone, l'app su Android, il sito")
    void theDevice() {
        MockHttpServletRequest iphone = get();
        iphone.addHeader("User-Agent", "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) MyonoApp/12");
        MockHttpServletRequest android = get();
        android.addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 15) wv MyonoApp/12");
        MockHttpServletRequest safari = get();
        safari.addHeader("User-Agent", "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) Safari/605");
        assertThat(AppOpenInterceptor.deviceOf(iphone)).isEqualTo(AppOpens.Device.IPHONE);
        assertThat(AppOpenInterceptor.deviceOf(android)).isEqualTo(AppOpens.Device.ANDROID);
        assertThat(AppOpenInterceptor.deviceOf(safari)).as("Safari su iPhone è il sito").isEqualTo(AppOpens.Device.WEB);
        assertThat(AppOpenInterceptor.deviceOf(new MockHttpServletRequest())).isEqualTo(AppOpens.Device.WEB);
    }
}
