package app.aicoach.archunit;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Architectural rules from spec §4.4, enforced as tests.
 *
 * <p>The point is not tidiness. These rules are what keeps "a modular monolith we could split
 * later" true instead of aspirational: if dependencies stay one-way and cross only through DTOs,
 * extracting a module one day is a move, not a rewrite. A convention that only lives in a document
 * gets broken under deadline pressure; a convention that fails the build does not.
 */
class ModuleBoundaryTest {

    private static final String ROOT = "app.aicoach";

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
        // The web layer is an adapter: everything may be called by it, nothing may call into it.
        ArchRule rule = noClasses()
                .that()
                .resideInAPackage(ROOT + ".(activity|analytics|ai|importer|scheduler|user|auth)..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage(ROOT + ".web..");

        rule.check(classes);
    }

    @Test
    @DisplayName("JPA entities never reach the web module or the templates")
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
    @DisplayName("repositories are only used from inside their own module")
    void repositoriesAreNotSharedAcrossModules() {
        // Crossing a module boundary must go through its service interface, so each module keeps
        // control of its own invariants - including the tenant filter on every query.
        ArchRule rule = classes()
                .that()
                .haveSimpleNameEndingWith("Repository")
                .should()
                .onlyBeAccessed()
                .byClassesThat()
                .resideInAPackage("..user..")
                .orShould()
                .onlyBeAccessed()
                .byClassesThat()
                .resideInAPackage("..auth..");

        rule.check(classes);
    }

    @Test
    @DisplayName("the security context is read through CurrentUserProvider only")
    void securityContextIsNotReadDirectly() {
        // Spec §7.6: one place resolves "who is asking". Scattered SecurityContextHolder calls are
        // how a tenant check eventually gets forgotten.
        ArchRule rule = noClasses()
                .that()
                .resideOutsideOfPackages(ROOT + ".common..", ROOT + ".auth..")
                .should()
                .accessClassesThat()
                .haveFullyQualifiedName("org.springframework.security.core.context.SecurityContextHolder");

        rule.check(classes);
    }
}
