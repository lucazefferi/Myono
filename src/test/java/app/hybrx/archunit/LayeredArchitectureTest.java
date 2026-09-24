package app.hybrx.archunit;

import app.hybrx.model.UserAccount;
import app.hybrx.security.CurrentUserProvider;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Structural rules, enforced as ordinary tests.
 *
 * <p>ArchUnit reads the compiled classes and checks who depends on whom, so a violation fails the
 * build the same way a broken test does. That matters because the rules here are the kind a
 * reviewer catches only on a good day — and the cost of missing one ranges from tangled code to a
 * data leak.
 *
 * <p>The project uses a layered (MVC) structure, so these rules police the direction of
 * dependencies between layers rather than boundaries between features.
 */
class LayeredArchitectureTest {

    private static final String ROOT = "app.hybrx";

    private static JavaClasses classes;

    @BeforeAll
    static void importClasses() {
        classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(ROOT);
    }

    @Test
    @DisplayName("dependencies flow one way: controller -> service -> repository")
    void layersAreRespected() {
        // The direction is the whole point. A repository that calls a service, or a service that
        // reaches back into a controller, turns the stack into a graph nobody can reason about.
        ArchRule rule = layeredArchitecture()
                .consideringOnlyDependenciesInLayers()
                .layer("Controller").definedBy(ROOT + ".controller..")
                .layer("Service").definedBy(ROOT + ".service..")
                .layer("Repository").definedBy(ROOT + ".repository..")

                .whereLayer("Controller").mayNotBeAccessedByAnyLayer()
                .whereLayer("Service").mayOnlyBeAccessedByLayers("Controller")
                .whereLayer("Repository").mayOnlyBeAccessedByLayers("Service");

        rule.check(classes);
    }

    @Test
    @DisplayName("controllers never touch a repository directly")
    void controllersGoThroughServices() {
        // Skipping the service layer also skips whatever that service enforces - above all the
        // tenant filter every query must carry (spec §7.6).
        ArchRule rule = noClasses()
                .that().resideInAPackage(ROOT + ".controller..")
                .should().dependOnClassesThat().resideInAPackage(ROOT + ".repository..");

        rule.check(classes);
    }

    @Test
    @DisplayName("JPA entities never leave the server side")
    void entitiesDoNotReachControllers() {
        // Views and JSON responses get DTOs: no lazy loading mid-render, and no template able to
        // read a field such as the password hash.
        ArchRule rule = noClasses()
                .that().resideInAPackage(ROOT + ".controller..")
                .should().dependOnClassesThat().areAnnotatedWith(jakarta.persistence.Entity.class);

        rule.check(classes);
    }

    @Test
    @DisplayName("the security context is read through CurrentUserProvider only")
    void securityContextIsNotReadDirectly() {
        // One place answers "who is asking?". Scattered lookups are how a tenant check eventually
        // gets forgotten (spec §7.6).
        ArchRule rule = noClasses()
                .that().resideOutsideOfPackages(ROOT + ".security..", ROOT + ".config..")
                .should().accessClassesThat()
                .haveFullyQualifiedName("org.springframework.security.core.context.SecurityContextHolder");

        rule.check(classes);
    }

    @Test
    @DisplayName("tenant repositories expose no naked findById or deleteById")
    void tenantRepositoriesAlwaysTakeTheUserId() {
        // The most valuable rule here. A lookup by id alone happily returns another athlete's
        // workout to anyone who guesses the identifier: it compiles, it passes functional tests,
        // and it is a data leak. Requiring the tenant in the signature makes the safe call the
        // easy one.
        ArchRule rule = noClasses()
                .that().haveSimpleNameEndingWith("Repository")
                .and().haveSimpleNameNotStartingWith("UserAccount") // users is the tenant table itself
                .should(declareTenantAwareFinders());

        rule.check(classes);
    }

    /**
     * And nobody calls the ones Spring Data inherits. The rule above looks at what a repository
     * <em>declares</em>; {@code findAllById}, {@code findById} and company come with every
     * repository and were not seen: {@code WeekRearrangementService} read planned sessions by id
     * alone and filtered the athlete in Java - the only read in the project with ownership on top of
     * the query instead of inside it (scan, giro 3, S-172). The accounts table is the tenant itself,
     * and a claimed import job is found by the id the queue handed its worker, not by one a person
     * sent.
     */
    @Test
    @DisplayName("no inherited lookup by id alone on an athlete's repository")
    void noInheritedLookupByIdAlone() {
        java.util.Set<String> byIdAlone = java.util.Set.of(
                "findById", "findAllById", "getReferenceById", "getById", "deleteById", "existsById");
        ArchRule rule = noClasses()
                .that().doNotHaveSimpleName("ImportJobQueue")
                .should().callMethodWhere(new com.tngtech.archunit.base.DescribedPredicate<>(
                        "an inherited lookup by id alone on an athlete's repository") {
                    @Override
                    public boolean test(com.tngtech.archunit.core.domain.JavaMethodCall call) {
                        String owner = call.getTargetOwner().getSimpleName();
                        return byIdAlone.contains(call.getName()) && owner.endsWith("Repository")
                                && !owner.equals("UserAccountRepository");
                    }
                });

        rule.check(classes);
    }

    @Test
    @DisplayName("services do not depend on the inbound web layer")
    void servicesStayFrameworkAgnostic() {
        // Business logic that imports HttpServletRequest cannot be called from a scheduled job or
        // reused behind a different entry point. That is the harm being prevented, and it is
        // caused by *inbound* types: the request, its parameter binding, its uploaded parts, the
        // thread-local that only exists while a controller is on the stack.
        //
        // Calling out to another system is the opposite direction and carries none of that: a
        // service that talks to Strava works exactly the same from a scheduled job. The ban used
        // to read "org.springframework.web..", which caught RestClient purely because Spring
        // files its HTTP client under a package whose name starts with "web" - a rule failing on
        // spelling rather than on substance. Listing the inbound packages keeps the protection
        // that matters (MultipartFile in a service is still a violation, which is why
        // UploadService takes a byte[]) and stops punishing the legitimate case.
        ArchRule rule = noClasses()
                .that().resideInAPackage(ROOT + ".service..")
                .should().dependOnClassesThat()
                .resideInAnyPackage(
                        "jakarta.servlet..",
                        "org.springframework.web.bind..",
                        "org.springframework.web.context..",
                        "org.springframework.web.multipart..",
                        "org.springframework.web.server..",
                        "org.springframework.web.servlet..");

        rule.check(classes);
    }

    /** Flags {@code findById} / {@code deleteById} overrides that do not also take a user id. */
    private static ArchCondition<JavaClass> declareTenantAwareFinders() {
        return new ArchCondition<>("declare only tenant-aware finders") {
            @Override
            public void check(JavaClass repository, ConditionEvents events) {
                repository.getMethods().stream()
                        .filter(m -> m.getName().equals("findById") || m.getName().equals("deleteById"))
                        .forEach(m -> events.add(SimpleConditionEvent.violated(repository,
                                "%s declares %s without a user id; use ...AndUserId instead"
                                        .formatted(repository.getSimpleName(), m.getName()))));
            }
        };
    }
}
