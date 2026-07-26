package app.koraei.archunit;

import app.koraei.activity.repository.ActivityRepository;
import app.koraei.common.CurrentUserProvider;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.base.DescribedPredicate;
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
 * Architectural rules from spec §4.4, enforced as tests.
 *
 * <p>The point is not tidiness. These rules are what keeps "a modular monolith we could split
 * later" true rather than aspirational: if dependencies stay one-way and cross only through DTOs,
 * extracting a module one day is a move, not a rewrite. A convention that lives only in a document
 * gets broken under deadline pressure; one that fails the build does not.
 */
class ModuleBoundaryTest {

    private static final String ROOT = "app.koraei";

    /** Business modules; {@code common} and {@code web} are cross-cutting and handled separately. */
    private static final String FEATURE_MODULES = "(activity|analytics|ai|importer|scheduler|user|auth)";

    private static JavaClasses classes;

    @BeforeAll
    static void importClasses() {
        classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(ROOT);
    }

    @Test
    @DisplayName("no feature module depends on the web module")
    void webIsALeaf() {
        // The web layer is an adapter: it may call anything, nothing may call into it.
        ArchRule rule = noClasses()
                .that()
                .resideInAPackage(ROOT + "." + FEATURE_MODULES + "..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage(ROOT + ".web..");

        rule.check(classes);
    }

    @Test
    @DisplayName("JPA entities never reach the web module")
    void entitiesStayInsideTheirModule() {
        // Views receive DTOs only: no lazy loading during rendering, and no chance of a template
        // reaching a field such as the password hash.
        ArchRule rule = noClasses()
                .that()
                .resideInAPackage(ROOT + ".web..")
                .should()
                .dependOnClassesThat()
                .areAnnotatedWith(jakarta.persistence.Entity.class);

        rule.check(classes);
    }

    @Test
    @DisplayName("a repository is only used inside its own module")
    void repositoriesDoNotCrossModuleBoundaries() {
        // Reaching into another module's repository bypasses the service that enforces that
        // module's rules — above all the tenant filter every query must carry (spec §7.6).
        ArchRule rule = classes()
                .that()
                .haveSimpleNameEndingWith("Repository")
                .should(beAccessedOnlyFromTheirOwnModule());

        rule.check(classes);
    }

    @Test
    @DisplayName("the security context is read through CurrentUserProvider only")
    void securityContextIsNotReadDirectly() {
        // Spec §7.6: one place answers "who is asking". Scattered SecurityContextHolder lookups are
        // how a tenant check eventually gets forgotten.
        ArchRule rule = noClasses()
                .that()
                .resideOutsideOfPackages(ROOT + ".common..", ROOT + ".auth..")
                .should()
                .accessClassesThat()
                .haveFullyQualifiedName("org.springframework.security.core.context.SecurityContextHolder");

        rule.check(classes);
    }

    @Test
    @DisplayName("tenant repositories expose no naked findById or deleteById")
    void tenantRepositoriesAlwaysTakeTheUserId() {
        // A lookup by id alone would happily return another athlete's data to anyone who guessed
        // the identifier. Declaring the tenant in the signature makes the safe call the easy one.
        ArchRule rule = noClasses()
                .that()
                .haveSimpleNameEndingWith("Repository")
                .and()
                .resideOutsideOfPackage(ROOT + ".user..") // users is the tenant table itself
                .should(declareTenantAwareFinders());

        rule.check(classes);
    }

    /**
     * Allows access to a repository only from classes in the same top-level module package, e.g.
     * {@code app.koraei.activity..} for {@code ActivityRepository}.
     */
    private static ArchCondition<JavaClass> beAccessedOnlyFromTheirOwnModule() {
        return new ArchCondition<>("be accessed only from their own module") {
            @Override
            public void check(JavaClass repository, ConditionEvents events) {
                String owningModule = moduleOf(repository);
                repository.getAccessesToSelf().forEach(access -> {
                    JavaClass caller = access.getOriginOwner();
                    String callerModule = moduleOf(caller);
                    boolean allowed = owningModule.equals(callerModule) || caller.equals(repository);
                    if (!allowed) {
                        events.add(SimpleConditionEvent.violated(repository,
                                "%s (module '%s') is accessed by %s (module '%s') at %s"
                                        .formatted(repository.getSimpleName(), owningModule,
                                                caller.getSimpleName(), callerModule,
                                                access.getSourceCodeLocation())));
                    }
                });
            }
        };
    }

    /** Flags {@code findById} / {@code deleteById} overrides that do not also take a user id. */
    private static ArchCondition<JavaClass> declareTenantAwareFinders() {
        return new ArchCondition<>("declare only tenant-aware finders") {
            @Override
            public void check(JavaClass repository, ConditionEvents events) {
                repository.getMethods().stream()
                        .filter(method -> method.getName().equals("findById") || method.getName().equals("deleteById"))
                        .forEach(method -> events.add(SimpleConditionEvent.violated(repository,
                                "%s declares %s without a user id; use ...AndUserId instead"
                                        .formatted(repository.getSimpleName(), method.getName()))));
            }
        };
    }

    /** @return the first package segment below the root, e.g. {@code activity} */
    private static String moduleOf(JavaClass type) {
        String name = type.getPackageName();
        if (!name.startsWith(ROOT + ".")) {
            return name;
        }
        String remainder = name.substring(ROOT.length() + 1);
        int dot = remainder.indexOf('.');
        return dot < 0 ? remainder : remainder.substring(0, dot);
    }

    /** Unused today, kept to document the intended predicate style for future rules. */
    @SuppressWarnings("unused")
    private static DescribedPredicate<JavaClass> inFeatureModule() {
        return new DescribedPredicate<>("reside in a feature module") {
            @Override
            public boolean test(JavaClass type) {
                return type.getPackageName().matches(ROOT + "\\." + FEATURE_MODULES + "(\\..*)?");
            }
        };
    }
}
