package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.resource.ResourceUrlProvider;

/** What htmx asks says which files it goes with; a whole page and a call of the phone do not (29/12). */
class PageFilesInterceptorTest {

    private static String said(String header) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/sessions/1/exercises/2/save");
        if (header != null) {
            request.addHeader(header, "true");
        }
        ResourceUrlProvider urls = mock(ResourceUrlProvider.class);
        when(urls.getForLookupPath(anyString())).thenAnswer(asked -> asked.<String>getArgument(0).replace("app.", "app-abc."));
        @SuppressWarnings("unchecked")
        ObjectProvider<ResourceUrlProvider> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(urls);
        MockHttpServletResponse response = new MockHttpServletResponse();
        new PageFilesInterceptor(provider).preHandle(request, response, new Object());
        return response.getHeader("X-Page-Files");
    }

    @Test
    @DisplayName("un pezzo chiesto da htmx dice i due file con la loro impronta; una pagina intera niente")
    void onlyThePieces() {
        assertThat(said("HX-Request")).isEqualTo("/css/app-abc.css /js/app-abc.js");
        assertThat(said(null)).isNull();
    }
}
