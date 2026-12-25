package app.myono.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.boot.autoconfigure.web.WebProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.util.FileCopyUtils;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.ResourceTransformer;
import org.springframework.web.servlet.resource.ResourceTransformerChain;
import org.springframework.web.servlet.resource.TransformedResource;
import org.springframework.web.servlet.resource.VersionResourceResolver;

/**
 * Serves the style sheets without their comments, which stay in the source.
 *
 * <p>On 25/12 {@code app.css} was 1.36 MB, 395 KB compressed, and most of it was comments; it holds the first drawing of
 * every page and a release changes its name, so every athlete downloaded them again. The chain keeps the result in memory.
 */
@Configuration
public class StyleSheetsConfig implements WebMvcConfigurer {

    private final WebProperties.Resources resources;

    public StyleSheetsConfig(WebProperties web) {
        this.resources = web.getResources();
    }

    /** The same year of cache and the same name with the hash as every other static file ({@code application.properties}). */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/css/**")
                .addResourceLocations("classpath:/static/css/")
                .setCacheControl(resources.getCache().getCachecontrol().toHttpCacheControl())
                .resourceChain(resources.getChain().isCache())
                .addResolver(new VersionResourceResolver().addContentVersionStrategy("/**"))
                .addTransformer(new WithoutComments());
    }

    static final class WithoutComments implements ResourceTransformer {

        @Override
        public Resource transform(HttpServletRequest request, Resource resource, ResourceTransformerChain chain)
                throws IOException {
            Resource sheet = chain.transform(request, resource);
            String name = sheet.getFilename();
            if (name == null || !name.endsWith(".css")) {
                return sheet;
            }
            String css = new String(FileCopyUtils.copyToByteArray(sheet.getInputStream()), StandardCharsets.UTF_8);
            return new TransformedResource(sheet, withoutComments(css).getBytes(StandardCharsets.UTF_8));
        }
    }

    /**
     * The sheet without comments and without the lines they leave empty. Text in quotes and an unquoted {@code url(...)}
     * are copied as they are; a comment between two words becomes an empty one, because it is what keeps them apart.
     */
    static String withoutComments(String css) {
        StringBuilder out = new StringBuilder(css.length() / 2);
        int i = 0;
        while (i < css.length()) {
            char c = css.charAt(i);
            int end;
            if (c == '/' && css.startsWith("/*", i)) {
                int close = css.indexOf("*/", i + 2);
                i = close < 0 ? css.length() : close + 2;
                if (separates(out, css, i)) {
                    out.append("/**/");
                }
                continue;
            } else if (c == '\\') {
                end = Math.min(i + 2, css.length());
            } else if (c == '"' || c == '\'') {
                end = endOfText(css, i);
            } else if (css.regionMatches(true, i, "url(", 0, 4)) {
                int inside = i + 4;
                while (inside < css.length() && Character.isWhitespace(css.charAt(inside))) {
                    inside++;
                }
                boolean quoted = inside < css.length() && (css.charAt(inside) == '"' || css.charAt(inside) == '\'');
                int close = quoted ? inside : css.indexOf(')', inside);
                end = close < 0 ? css.length() : close;
            } else if (c == '\n') {
                dropAnEmptyLine(out);
                end = i + 1;
            } else {
                end = i + 1;
            }
            out.append(css, i, end);
            i = end;
        }
        return out.toString();
    }

    private static boolean separates(StringBuilder before, String css, int after) {
        if (before.isEmpty() || after >= css.length()) {
            return false;
        }
        return !apart(before.charAt(before.length() - 1)) && !apart(css.charAt(after));
    }

    private static boolean apart(char c) {
        return Character.isWhitespace(c) || c == '{' || c == '}' || c == ';';
    }

    private static int endOfText(String css, int start) {
        for (int i = start + 1; i < css.length(); i++) {
            if (css.charAt(i) == '\\') {
                i++;
            } else if (css.charAt(i) == css.charAt(start)) {
                return i + 1;
            }
        }
        return css.length();
    }

    /** Takes back the spaces of a line that has nothing else, and the line break before them. */
    private static void dropAnEmptyLine(StringBuilder out) {
        int length = out.length();
        while (length > 0 && (out.charAt(length - 1) == ' ' || out.charAt(length - 1) == '\t'
                || out.charAt(length - 1) == '\r')) {
            length--;
        }
        if (length == 0) {
            out.setLength(0);
        } else if (out.charAt(length - 1) == '\n') {
            out.setLength(length - 1);
        }
    }
}
