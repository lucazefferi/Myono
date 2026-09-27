package app.hybrx.view;

import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

/**
 * The validator as the application has it: the {@code {key}} of a constraint read from {@code messages}, as
 * Spring Boot does with the application's message source. Without it a refused field would read
 * {@code {validation.healthConsent.required}} in a test and a sentence in production.
 */
final class TestValidators {

    private TestValidators() {
    }

    static LocalValidatorFactoryBean withTheMessages() {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.setValidationMessageSource(messages);
        validator.afterPropertiesSet();
        return validator;
    }
}
