// Suppress the 'FunctionName' rule because it cannot detect that this is a test file.
// Suppress the 'ForbiddenMethodCall' rule because we can use println here.
// Suppress the 'KotlinPrintToLogpoint' rule because we can use println here instead of Logpoints.
@file:Suppress("FunctionName", "ForbiddenMethodCall", "KotlinPrintToLogpoint")

package se.uulm.snowballr.backend.arch

import com.tngtech.archunit.base.DescribedPredicate.not
import com.tngtech.archunit.core.domain.JavaClass
import com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage
import com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage
import com.tngtech.archunit.core.domain.JavaClasses
import com.tngtech.archunit.core.domain.JavaMethod
import com.tngtech.archunit.core.domain.JavaModifier
import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.junit.AnalyzeClasses
import com.tngtech.archunit.junit.ArchTest
import com.tngtech.archunit.junit.ArchTests
import com.tngtech.archunit.lang.ArchCondition
import com.tngtech.archunit.lang.ConditionEvents
import com.tngtech.archunit.lang.SimpleConditionEvent
import com.tngtech.archunit.lang.conditions.ArchConditions.haveNameMatching
import com.tngtech.archunit.lang.conditions.ArchConditions.haveSimpleName
import com.tngtech.archunit.lang.conditions.ArchConditions.haveSimpleNameEndingWith
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import com.tngtech.archunit.library.Architectures
import com.tngtech.archunit.library.Architectures.layeredArchitecture
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices
import com.tngtech.archunit.library.metrics.ArchitectureMetrics
import com.tngtech.archunit.library.metrics.MetricsComponents
import jakarta.validation.Valid
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import se.uulm.snowballr.backend.model.dto.paper.Author
import se.uulm.snowballr.backend.model.dto.paper.ExternalId
import se.uulm.snowballr.backend.model.dto.project.ReviewDecisionMatrix

private const val BASE_PACKAGE = "se.uulm.snowballr.backend"

/** DTO value types that response models may nest as-is (see wiki/Contributing.md). Enums are always allowed. */
private val NESTABLE_DTO_VALUE_TYPES: Set<Class<*>> = setOf(
    Author::class.java,
    ExternalId::class.java,
    ReviewDecisionMatrix::class.java,
)

@AnalyzeClasses(packages = [BASE_PACKAGE], importOptions = [ImportOption.DoNotIncludeTests::class])
@Suppress("UNUSED")
class LayerArchitectureTest {
    @ArchTest
    val structureRules: ArchTests = ArchTests.`in`(StructureRules::class.java)

    @ArchTest
    val namingConventions: ArchTests = ArchTests.`in`(NamingConventions::class.java)

    @ArchTest
    val metrics: ArchTests = ArchTests.`in`(Metrics::class.java)
}

private class StructureRules {
    companion object {
        // Layer names
        private const val MAIN = "Main"
        private const val VALIDATION = "Input Validation"
        private const val GRPC = "gRPC Server"
        private const val SERVICE = "Service"
        private const val ACCESS = "Access"
        private const val REPO = "Repository"
        private const val TABLE = "Table"
        private const val DB = "DB"
        private const val SCHEDULER = "Scheduler"
        private const val FETCHER = "Fetcher"
        private const val MATCHING = "Matching"
        private const val NORMALIZATION = "Normalization"
        private const val REST = "REST API"
    }

    private fun Architectures.LayeredArchitecture.snowballRLayers() = this
        // Main layer: Main.kt and Module.kt
        .layer(MAIN)
        .definedBy(BASE_PACKAGE)
        // Input validation layer
        .layer(VALIDATION)
        .definedBy("$BASE_PACKAGE.validation..")
        // gRPC Server layer including the interceptors
        .layer(GRPC)
        .definedBy("$BASE_PACKAGE.grpc..")
        // Service layer
        .layer(SERVICE)
        .definedBy("$BASE_PACKAGE.service..")
        // Access Checkers
        .layer(ACCESS)
        .definedBy("$BASE_PACKAGE.access..")
        // Repository layer
        .layer(REPO)
        .definedBy("$BASE_PACKAGE.repository..")
        // Table layer
        .layer(TABLE)
        .definedBy("$BASE_PACKAGE.table..")
        // DB layer
        .layer(DB)
        .definedBy("$BASE_PACKAGE.db..")
        // Scheduler / Cron Jobs
        .layer(SCHEDULER)
        .definedBy("$BASE_PACKAGE.scheduler..")
        // Fetcher
        .layer(FETCHER)
        .definedBy("$BASE_PACKAGE.fetcher..")
        // Paper Matching
        .layer(MATCHING)
        .definedBy("$BASE_PACKAGE.matching..")
        // Paper normalization, shared by the Fetcher and Service layers
        .layer(NORMALIZATION)
        .definedBy("$BASE_PACKAGE.normalization..")
        // REST API
        .layer(REST)
        .definedBy("$BASE_PACKAGE.rest..")

    @ArchTest
    fun `When the layer architecture is violated, then this test should fail (all deps)`(classes: JavaClasses) {
        layeredArchitecture()
            .consideringAllDependencies()
            .snowballRLayers()
            // Checks
            .whereLayer(MAIN)
            .mayNotBeAccessedByAnyLayer()
            .whereLayer(VALIDATION)
            .mayOnlyBeAccessedByLayers(GRPC)
            .whereLayer(GRPC)
            .mayOnlyBeAccessedByLayers(REST)
            .whereLayer(SERVICE)
            .mayOnlyBeAccessedByLayers(GRPC, MAIN, REST)
            .whereLayer(ACCESS)
            .mayOnlyBeAccessedByLayers(SERVICE, MAIN)
            .whereLayer(REPO)
            .mayOnlyBeAccessedByLayers(SERVICE, ACCESS, SCHEDULER, MAIN, FETCHER)
            .whereLayer(TABLE)
            .mayOnlyBeAccessedByLayers(REPO, DB)
            .whereLayer(DB)
            .mayOnlyBeAccessedByLayers(MAIN, REPO)
            .whereLayer(SCHEDULER)
            .mayOnlyBeAccessedByLayers(MAIN)
            .whereLayer(FETCHER)
            .mayOnlyBeAccessedByLayers(MAIN, SERVICE)
            .whereLayer(MATCHING)
            .mayOnlyBeAccessedByLayers(FETCHER, MAIN)
            .whereLayer(NORMALIZATION)
            .mayOnlyBeAccessedByLayers(FETCHER, SERVICE)
            .whereLayer(REST)
            .mayOnlyBeAccessedByLayers(MAIN)
            .check(classes)
    }

    @ArchTest
    fun `When the layer architecture is violated, then this test should fail (only layer deps)`(classes: JavaClasses) {
        layeredArchitecture()
            .consideringOnlyDependenciesInLayers()
            .snowballRLayers()
            // Checks
            .whereLayer(MAIN)
            .mayOnlyAccessLayers(SERVICE, ACCESS, REPO, DB, SCHEDULER, FETCHER, MATCHING, REST)
            .whereLayer(VALIDATION)
            .mayNotAccessAnyLayer()
            .whereLayer(GRPC)
            .mayOnlyAccessLayers(SERVICE, VALIDATION)
            .whereLayer(SERVICE)
            .mayOnlyAccessLayers(REPO, ACCESS, FETCHER, NORMALIZATION)
            .whereLayer(ACCESS)
            .mayOnlyAccessLayers(REPO)
            .whereLayer(REPO)
            .mayOnlyAccessLayers(TABLE, DB)
            .whereLayer(TABLE)
            .mayNotAccessAnyLayer()
            .whereLayer(DB)
            .mayOnlyAccessLayers(TABLE)
            .whereLayer(SCHEDULER)
            .mayOnlyAccessLayers(REPO)
            .whereLayer(FETCHER)
            .mayOnlyAccessLayers(REPO, MATCHING, NORMALIZATION)
            .whereLayer(MATCHING)
            .mayNotAccessAnyLayer()
            .whereLayer(NORMALIZATION)
            .mayNotAccessAnyLayer()
            .whereLayer(REST)
            .mayOnlyAccessLayers(SERVICE, GRPC)
            .check(classes)
    }

    @ArchTest
    fun `When the project's classes contains cycles, then this test should fail`(classes: JavaClasses) {
        slices()
            .matching("$BASE_PACKAGE.(*)..")
            .should()
            .beFreeOfCycles()
            .check(classes)
    }

    @ArchTest
    fun `When a class is in the base package, then it should not access the generated gRPC code`(classes: JavaClasses) {
        noClasses()
            .that()
            .resideInAPackage("$BASE_PACKAGE..")
            .and(not(resideInAnyPackage("$BASE_PACKAGE.grpc..", "$BASE_PACKAGE.validation..")))
            .should()
            .dependOnClassesThat()
            .resideInAPackage("snowballr..")
            .because("Only the gRPC and validation layers may access the generated gRPC code")
            .check(classes)
    }

    @ArchTest
    fun `When a class is outside the context package, then it should not access the MDC`(classes: JavaClasses) {
        noClasses()
            .that()
            .resideOutsideOfPackage("$BASE_PACKAGE.context..")
            .should()
            .accessClassesThat()
            .haveFullyQualifiedName("org.slf4j.MDC")
            .because(
                "a plain MDC entry does not survive dispatcher hops in coroutine code, so correlation IDs " +
                    "are silently lost. Use RequestContext, which mirrors requestId and userId into the MDC " +
                    "via a ThreadContextElement",
            )
            .check(classes)
    }

    @ArchTest
    fun `When a class is a REST controller, then it should be behind the REST API feature flag`(classes: JavaClasses) {
        classes()
            .that()
            .areAnnotatedWith(RestController::class.java)
            .should()
            .beAnnotatedWith(ConditionalOnBooleanProperty::class.java)
            .because("the REST API must stay disabled unless REST_API_ENABLED is set")
            .check(classes)
    }

    @ArchTest
    fun `When a REST controller method returns a DTO, then this test should fail`(classes: JavaClasses) {
        methods()
            .that()
            .areDeclaredInClassesThat()
            .areAnnotatedWith(RestController::class.java)
            .and()
            .arePublic()
            .should(notReturnTypesFrom("$BASE_PACKAGE.model.dto.."))
            .because(
                "DTOs are internal models: every field added to them would be exposed by default. Return a " +
                    "Response model from the model.outgoing package that maps only the intended fields",
            )
            .check(classes)
    }

    @ArchTest
    fun `When a response model has a DTO field, then this test should fail`(classes: JavaClasses) {
        classes()
            .that()
            .resideInAPackage("$BASE_PACKAGE.model.outgoing..")
            .should(notHaveFieldTypesFrom("$BASE_PACKAGE.model.dto..", allowed = NESTABLE_DTO_VALUE_TYPES))
            .because(
                "a nested DTO exposes every field added to it later. Map it into a Response model, or add it to " +
                    "NESTABLE_DTO_VALUE_TYPES if it is a small value type without internal or sensitive data",
            )
            .check(classes)
    }

    @ArchTest
    fun `When a request body exists in the controller package, then it should be annotated with @Valid`(
        classes: JavaClasses,
    ) {
        methods()
            .that()
            .areDeclaredInClassesThat()
            .resideInAPackage("..rest.controllers..")
            .should(object : ArchCondition<JavaMethod>("annotate every @RequestBody with @Valid") {
                override fun check(method: JavaMethod, events: ConditionEvents) {
                    method.parameters
                        .filter {
                            it.isAnnotatedWith(RequestBody::class.java) && !it.isAnnotatedWith(Valid::class.java)
                        }
                        .forEach {
                            events.add(SimpleConditionEvent.violated(method, "${method.fullName}: ${it.index}"))
                        }
                }
            })
            .check(classes)
    }

    /**
     * Fails for a class with a non-static field whose type, or any of its type arguments (e.g. `List<Paper>`),
     * resides in [pkg], unless that type is an enum or in [allowed].
     */
    private fun notHaveFieldTypesFrom(pkg: String, allowed: Set<Class<*>>) =
        object : ArchCondition<JavaClass>("not have field types residing in package '$pkg'") {
            override fun check(javaClass: JavaClass, events: ConditionEvents) {
                javaClass.fields
                    .filterNot { JavaModifier.STATIC in it.modifiers }
                    .forEach { field ->
                        field.type.allInvolvedRawTypes
                            .filter { resideInAPackage(pkg).test(it) }
                            .filterNot { it.isEnum || allowed.any(it::isEquivalentTo) }
                            .forEach {
                                val message = "${field.fullName} has type ${it.name} in ${field.sourceCodeLocation}"
                                events.add(SimpleConditionEvent.violated(field, message))
                            }
                    }
            }
        }

    /**
     * Fails for a method whose return type, or any of its type arguments (e.g. `List<User>`), resides in [pkg].
     */
    private fun notReturnTypesFrom(pkg: String) =
        object : ArchCondition<JavaMethod>("not return types residing in package '$pkg'") {
            override fun check(method: JavaMethod, events: ConditionEvents) {
                method.returnType.allInvolvedRawTypes
                    .filter { resideInAPackage(pkg).test(it) }
                    .forEach {
                        val message = "${method.fullName} returns ${it.name} in ${method.sourceCodeLocation}"
                        events.add(SimpleConditionEvent.violated(method, message))
                    }
            }
        }
}

private class NamingConventions {
    @ArchTest
    fun `When a class is in the validation package, then it should have the 'Validator' suffix`(classes: JavaClasses) {
        classes()
            .that()
            .resideInAPackage("$BASE_PACKAGE.validation..")
            .should()
            .haveSimpleNameEndingWith("Validator")
            .orShould(haveSimpleNameEndingWith("ValidatorKt")) // kotlin class
            .orShould(haveSimpleName("ValidationHelperKt")) // exception
            .orShould(haveNameMatching($$".*inlined\\$zipOrAccumulate\\$.*")) // inlined function exception
            .orShould(haveNameMatching($$".*\\$WhenMappings")) // synthetic class for `when` over an enum
            .orShould(haveNameMatching(".*validate.*")) // inlined function exception
            .because("All validators should have the 'Validator' suffix")
            .check(classes)
    }

    @ArchTest
    fun `When a class is in the service package, then it should have the 'Service' suffix`(classes: JavaClasses) {
        classes()
            .that()
            .resideInAPackage("$BASE_PACKAGE.service..")
            .should()
            .haveNameMatching(".*Service.*")
            .because("All services should have the 'Service' suffix")
            .check(classes)
    }

    @ArchTest
    fun `When a class is in the access package, then it should have the 'AccessRule' or 'AccessChecker' suffix`(
        classes: JavaClasses,
    ) {
        // Only access checkers
        classes()
            .that()
            .resideInAPackage("$BASE_PACKAGE.access..")
            .and(not(resideInAPackage("$BASE_PACKAGE.access.rules..")))
            .should()
            .haveNameMatching(".*AccessChecker.*")
            .because("All access checkers should have the 'AccessChecker' suffix")
            .check(classes)

        // Only access rules
        classes()
            .that()
            .resideInAPackage("$BASE_PACKAGE.access.rules..")
            .should()
            .haveNameMatching(".*AccessRule.*")
            .because("All access rules should have the 'AccessRule' suffix")
            .check(classes)
    }

    @ArchTest
    fun `When a class is in the repository package, then it should have the 'TableRepo' suffix`(classes: JavaClasses) {
        classes()
            .that()
            .resideInAPackage("$BASE_PACKAGE.repository..")
            .should()
            .haveNameMatching(".*TableRepo.*")
            .orShould(haveNameMatching(".*RepoHelperKt.*")) // exception
            .orShould(haveNameMatching(".*RepoResultHelperKt.*")) // exception
            .orShould(haveSimpleName("SqlStateHelperKt")) // exception
            .orShould(haveSimpleName("SqlFunctionsKt")) // exception
            .because("All repositories should have the 'TableRepo' suffix")
            .check(classes)
    }

    @ArchTest
    fun `When a class is in the table package, then it should have the 'Table' suffix`(classes: JavaClasses) {
        // Only tables and helpers, not column types
        classes()
            .that()
            .resideInAPackage("$BASE_PACKAGE.table..")
            .and(not(resideInAPackage("$BASE_PACKAGE.table.columntypes")))
            .should()
            .haveSimpleNameEndingWith("Table")
            .orShould(haveSimpleNameEndingWith("TableKt")) // kotlin class
            .orShould(haveSimpleNameEndingWith("ColumnHelperKt")) // exception
            .orShould(haveSimpleName("TableHelperKt")) // exception
            .orShould(haveNameMatching($$".*inlined\\$json\\$.*")) // inlined function exception
            .orShould(haveNameMatching($$".*inlined\\$obfuscatedJson\\$.*")) // inlined function exception
            .because("All tables should have the 'Table' suffix")
            .check(classes)

        // Only column types
        classes()
            .that()
            .resideInAPackage("$BASE_PACKAGE.table.columntypes..")
            .should()
            .haveNameMatching(".*ColumnType.*")
            .because("All column types should have the 'ColumnType' suffix")
            .check(classes)
    }
}

private class Metrics {
    @ArchTest
    fun `Print Lakos Metrics`(classes: JavaClasses) {
        val packages = classes.getPackage(BASE_PACKAGE).subpackages
        val components = MetricsComponents.fromPackages(packages)
        val metrics = ArchitectureMetrics.lakosMetrics(components)

        println("== Lakos Metrics ==")
        println("CCD:  " + metrics.cumulativeComponentDependency)
        println("ACD:  " + metrics.averageComponentDependency)
        println("RACD: " + metrics.relativeAverageComponentDependency)
        println("NCCD: " + metrics.normalizedCumulativeComponentDependency)
    }

    @ArchTest
    fun `Print Dependency Metrics`(classes: JavaClasses) {
        val packages = classes.getPackage(BASE_PACKAGE).subpackages
        val components = MetricsComponents.fromPackages(packages)
        val metrics = ArchitectureMetrics.componentDependencyMetrics(components)

        println("== Component Dependency Metrics ==")
        val identifiers = arrayOf("repository", "service", "validation")
        for (identifier in identifiers) {
            val finalIdentifier = "$BASE_PACKAGE.$identifier"
            println("=== $finalIdentifier ===")
            println("Ce: " + metrics.getEfferentCoupling(finalIdentifier))
            println("Ca: " + metrics.getAfferentCoupling(finalIdentifier))
            println("I:  " + metrics.getInstability(finalIdentifier))
            println("A:  " + metrics.getAbstractness(finalIdentifier))
            println("D:  " + metrics.getNormalizedDistanceFromMainSequence(finalIdentifier))
        }
    }

    @ArchTest
    fun `Print Dowalil Visibility Metrics`(classes: JavaClasses) {
        val packages = classes.getPackage(BASE_PACKAGE).subpackages
        val components = MetricsComponents.fromPackages(packages)
        val metrics = ArchitectureMetrics.visibilityMetrics(components)

        println("== Dowalil Visibility Metrics ==")
        println("ARV: " + metrics.averageRelativeVisibility)
        println("GRV: " + metrics.globalRelativeVisibility)

        val identifiers = arrayOf("repository", "service", "validation")
        val maxLength = identifiers.maxOf { it.length } + "$BASE_PACKAGE.".length
        for (identifier in identifiers) {
            val finalIdentifier = "$BASE_PACKAGE.$identifier"
            val displayId = "$finalIdentifier:".padEnd(maxLength)
            println(
                "RV of $displayId " + metrics.getRelativeVisibility(finalIdentifier),
            )
        }
    }
}
