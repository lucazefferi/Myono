package app.myono;

import org.springframework.boot.bootstrap.DefaultBootstrapContext;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.DefaultResourceLoader;

/**
 * L'ambiente della produzione, per le prove che leggono un valore come lo legge lei: {@code application.properties} e
 * {@code application-prod.properties} caricati da Spring Boot con il profilo {@code prod}, come nel {@code Dockerfile}.
 * Senza le variabili e le proprietà di sistema di questa macchina: in produzione i limiti non vengono da lì.
 *
 * <p>Una classe sola per le due prove che ne hanno bisogno ({@link TheLimitsPageIsCurrentTest} e, dal 14/11, il fusibile in
 * euro): due copie dello stesso caricamento sono due modi di leggere la produzione che si allontanano.
 */
public final class ProductionSettings {

    private ProductionSettings() {
    }

    public static ConfigurableEnvironment environment() {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        ConfigDataEnvironmentPostProcessor.applyTo(
                environment, new DefaultResourceLoader(), new DefaultBootstrapContext(), "prod");
        return environment;
    }
}
