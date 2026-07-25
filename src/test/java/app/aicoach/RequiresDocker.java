package app.aicoach;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.junit.jupiter.api.condition.EnabledIf;

/**
 * Marks a test that needs a working Docker daemon (Testcontainers).
 *
 * <p>Without Docker the test is skipped rather than failing with an error about container startup,
 * which says nothing about the code under test. CI always provides Docker, so integration coverage
 * is never quietly lost there — this only spares developers on a machine without it.
 *
 * <p>Must be placed on each test class: JUnit's {@code @EnabledIf} is not {@code @Inherited}, so
 * putting it only on {@link DatabaseIntegrationTestBase} would have no effect.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@EnabledIf("app.aicoach.DatabaseIntegrationTestBase#dockerAvailable")
public @interface RequiresDocker {
}
