package by.andd3dfx.build

import org.gradle.api.Project
import org.gradle.api.artifacts.Dependency
import org.gradle.api.artifacts.ModuleDependency
import org.gradle.kotlin.dsl.dependencies
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DependenciesTest {

    private fun newProject(springBootVersion: String = "2.7.18"): Project =
        ProjectBuilder.builder().build().also {
            it.extensions.extraProperties["springBootVersion"] = springBootVersion
            it.plugins.apply("java")
        }

    private fun Project.deps(configuration: String): List<Dependency> =
        configurations.getByName(configuration).dependencies.toList()

    private fun List<Dependency>.find(group: String, name: String): Dependency? =
        firstOrNull { it.group == group && it.name == name }

    private fun List<Dependency>.require(group: String, name: String): Dependency =
        find(group, name) ?: error("Dependency $group:$name not found in ${map { "${it.group}:${it.name}:${it.version}" }}")

    @Test
    fun `dependency version constants look like versions`() {
        val versionPattern = Regex("""\d+\.\d+(\.\d+)?([.-][A-Za-z0-9]+)*""")
        listOf(
            DependencyVersions.LOMBOK,
            DependencyVersions.SPRING_CLOUD,
            DependencyVersions.MAP_STRUCT,
            DependencyVersions.SPRING_DOC,
            DependencyVersions.SWAGGER,
            DependencyVersions.POSTGRES,
            DependencyVersions.TEST_CONTAINERS,
        ).forEach { version ->
            assertTrue(versionPattern.matches(version), "Unexpected version format: $version")
        }
    }

    @Test
    fun `SPRING_BOOT version is taken from project property`() {
        val project = newProject("3.5.16")

        assertEquals("3.5.16", DependencyVersions(project).SPRING_BOOT)
    }

    @Test
    fun `springBoot adds Boot BOM platform and requested starters`() {
        val project = newProject("2.7.18")

        project.dependencies {
            springBoot(project) {
                web()
                dataJpa()
                validation()
                actuator()
                security()
                test()
                configurationProcessor()
            }
        }

        val implementation = project.deps("implementation")
        val bom = implementation.require("org.springframework.boot", "spring-boot-dependencies")
        assertEquals("2.7.18", bom.version)
        listOf(
            "spring-boot-starter-web",
            "spring-boot-starter-data-jpa",
            "spring-boot-starter-validation",
            "spring-boot-starter-actuator",
            "spring-boot-starter-security",
        ).forEach { starter ->
            val dependency = implementation.require("org.springframework.boot", starter)
            assertNull(dependency.version, "$starter version should be managed by the Boot BOM")
        }
        assertNotNull(project.deps("testImplementation").find("org.springframework.boot", "spring-boot-starter-test"))
        assertNotNull(project.deps("annotationProcessor").find("org.springframework.boot", "spring-boot-configuration-processor"))
    }

    @Test
    fun `springBoot starter helpers use expected configurations`() {
        val project = newProject()

        project.dependencies {
            springBoot(project) {
                springBoot()
                webFlux()
                thymeleaf()
                web(testImplementation)
            }
        }

        val implementation = project.deps("implementation")
        implementation.require("org.springframework.boot", "spring-boot-starter")
        implementation.require("org.springframework.boot", "spring-boot-starter-webflux")
        implementation.require("org.springframework.boot", "spring-boot-starter-thymeleaf")
        project.deps("testImplementation").require("org.springframework.boot", "spring-boot-starter-web")
    }

    @Test
    fun `springBoot ws starter also adds wsdl4j`() {
        val project = newProject()
        lateinit var wsDependency: Dependency

        project.dependencies {
            springBoot(project) {
                wsDependency = ws()
            }
        }

        assertEquals("spring-boot-starter-web-services", wsDependency.name)
        val implementation = project.deps("implementation")
        implementation.require("org.springframework.boot", "spring-boot-starter-web-services")
        implementation.require("wsdl4j", "wsdl4j")
    }

    @Test
    fun `springBoot cloud adds Spring Cloud BOM and starters with default version`() {
        val project = newProject()

        project.dependencies {
            springBoot(project) {
                cloud {
                    gateway()
                    config()
                    configServer()
                    kafkaBus()
                }
            }
        }

        val implementation = project.deps("implementation")
        assertEquals(
            DependencyVersions.SPRING_CLOUD,
            implementation.require("org.springframework.cloud", "spring-cloud-dependencies").version
        )
        listOf(
            "spring-cloud-starter-gateway",
            "spring-cloud-starter-config",
            "spring-cloud-config-server",
            "spring-cloud-starter-bus-kafka",
        ).forEach { starter ->
            assertNotNull(implementation.find("org.springframework.cloud", starter), "$starter expected")
        }
    }

    @Test
    fun `springBoot cloud supports explicit Spring Cloud version`() {
        val project = newProject()

        project.dependencies {
            springBoot(project) {
                cloud(version = "2024.0.0") {
                    gateway()
                }
            }
        }

        assertEquals(
            "2024.0.0",
            project.deps("implementation").require("org.springframework.cloud", "spring-cloud-dependencies").version
        )
    }

    @Test
    fun `lombok is added to compile and annotation processing configurations`() {
        val project = newProject()

        project.dependencies { lombok() }

        listOf("compileOnly", "annotationProcessor", "testCompileOnly", "testAnnotationProcessor").forEach { configuration ->
            val lombok = project.deps(configuration).require("org.projectlombok", "lombok")
            assertEquals(DependencyVersions.LOMBOK, lombok.version, "Unexpected lombok version in $configuration")
        }
    }

    @Test
    fun `lombok supports explicit version`() {
        val project = newProject()

        project.dependencies { lombok("1.18.46") }

        assertEquals("1.18.46", project.deps("compileOnly").require("org.projectlombok", "lombok").version)
        assertEquals("1.18.46", project.deps("annotationProcessor").require("org.projectlombok", "lombok").version)
    }

    @Test
    fun `mapstruct adds library and annotation processors`() {
        val project = newProject()

        project.dependencies { mapstruct() }

        assertEquals(DependencyVersions.MAP_STRUCT, project.deps("implementation").require("org.mapstruct", "mapstruct").version)
        assertEquals(
            DependencyVersions.MAP_STRUCT,
            project.deps("annotationProcessor").require("org.mapstruct", "mapstruct-processor").version
        )
        assertEquals(
            DependencyVersions.MAP_STRUCT,
            project.deps("testAnnotationProcessor").require("org.mapstruct", "mapstruct-processor").version
        )
    }

    @Test
    fun `mapstruct supports explicit version`() {
        val project = newProject()

        project.dependencies { mapstruct("1.6.3") }

        assertEquals("1.6.3", project.deps("implementation").require("org.mapstruct", "mapstruct").version)
        assertEquals("1.6.3", project.deps("annotationProcessor").require("org.mapstruct", "mapstruct-processor").version)
    }

    @Test
    fun `springDoc and swagger dependencies are added`() {
        val project = newProject()

        project.dependencies {
            springDoc()
            swagger()
        }

        val implementation = project.deps("implementation")
        assertEquals(DependencyVersions.SPRING_DOC, implementation.require("org.springdoc", "springdoc-openapi-ui").version)
        assertEquals(DependencyVersions.SWAGGER, implementation.require("io.swagger", "swagger-annotations").version)

        val models = implementation.require("io.swagger", "swagger-models") as ModuleDependency
        assertEquals(DependencyVersions.SWAGGER, models.version)
        assertTrue(
            models.excludeRules.any { it.group == "org.slf4j" && it.module == "slf4j-api" },
            "swagger-models should exclude slf4j-api, got ${models.excludeRules}"
        )
    }

    @Test
    fun `springDoc and swagger support explicit versions`() {
        val project = newProject()

        project.dependencies {
            springDoc("2.8.17")
            swagger("1.6.14")
        }

        val implementation = project.deps("implementation")
        assertEquals("2.8.17", implementation.require("org.springdoc", "springdoc-openapi-ui").version)
        assertEquals("1.6.14", implementation.require("io.swagger", "swagger-annotations").version)
    }

    @Test
    fun `managed dependencies are added without explicit versions`() {
        val project = newProject()

        project.dependencies {
            validation()
            h2()
            flywayCore()
            postgres()
            apacheCommonsLang()
        }

        val implementation = project.deps("implementation")
        assertNull(implementation.require("jakarta.validation", "jakarta.validation-api").version)
        assertNull(implementation.require("com.h2database", "h2").version)
        assertNull(implementation.require("org.flywaydb", "flyway-core").version)
        assertEquals(DependencyVersions.POSTGRES, implementation.require("org.postgresql", "postgresql").version)
        assertNull(implementation.require("org.apache.commons", "commons-lang3").version)
    }

    @Test
    fun `testContainers helpers add dependencies to testImplementation`() {
        val project = newProject()

        project.dependencies {
            testContainers()
            postgresTestContainers()
        }

        val testImplementation = project.deps("testImplementation")
        assertEquals(
            DependencyVersions.TEST_CONTAINERS,
            testImplementation.require("org.testcontainers", "testcontainers").version
        )
        assertEquals(
            DependencyVersions.TEST_CONTAINERS,
            testImplementation.require("org.testcontainers", "junit-jupiter").version
        )
        assertEquals(
            DependencyVersions.TEST_CONTAINERS,
            testImplementation.require("org.testcontainers", "postgresql").version
        )
    }

    @Test
    fun `testContainers helpers support explicit version`() {
        val project = newProject()

        project.dependencies {
            testContainers("1.20.0")
            postgresTestContainers("1.20.0")
        }

        val testImplementation = project.deps("testImplementation")
        assertEquals("1.20.0", testImplementation.require("org.testcontainers", "testcontainers").version)
        assertEquals("1.20.0", testImplementation.require("org.testcontainers", "junit-jupiter").version)
        assertEquals("1.20.0", testImplementation.require("org.testcontainers", "postgresql").version)
    }
}
