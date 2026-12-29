package by.andd3dfx.build

import by.andd3dfx.build.Plugins.Companion.plugins
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.plugins.quality.CheckstyleExtension
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.testing.Test as GradleTest
import org.gradle.api.tasks.testing.junitplatform.JUnitPlatformOptions
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.testfixtures.ProjectBuilder
import org.gradle.testing.jacoco.tasks.JacocoReport
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ProjectConventionsTest {

    private fun newProject(name: String = "test-project", dir: File? = null): Project =
        if (dir == null) ProjectBuilder.builder().withName(name).build()
        else ProjectBuilder.builder().withName(name).withProjectDir(dir).build()

    private fun Project.testTask(): GradleTest = tasks.getByName("test") as GradleTest

    private fun Project.compileJavaTask(): JavaCompile = tasks.getByName("compileJava") as JavaCompile

    private fun Project.assertStandardRepositories() {
        val repos = repositories
        assertTrue(repos.any { it.name == "MavenLocal" }, "MavenLocal repository expected")
        assertTrue(repos.any { it.name == "MavenRepo" }, "Maven Central repository expected")
        assertTrue(
            repos.filterIsInstance<MavenArtifactRepository>()
                .any { it.url.toString().startsWith("https://plugins.gradle.org/m2") },
            "Gradle Plugin Portal repository expected"
        )
    }

    @Test
    fun `root sets version and adds standard repositories to all projects`() {
        val dir = File.createTempFile("build-src-utils-root", "").apply { delete(); mkdirs() }
        try {
            val root = newProject("root", dir)
            val child = ProjectBuilder.builder().withName("child").withParent(root).withProjectDir(File(dir, "child")).build()

            root.root("1.2.3")

            assertEquals("1.2.3", root.version.toString())
            root.assertStandardRepositories()
            child.assertStandardRepositories()
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `plugins helper applies Spring Boot plugin`() {
        val project = newProject("boot-app")

        project.plugins { springBoot() }

        assertTrue(project.plugins.hasPlugin("org.springframework.boot"))
    }

    @Test
    fun `javaProject applies java plugin with Java 21 and UTF-8 encoding by default`() {
        val project = newProject()

        project.javaProject()

        assertTrue(project.plugins.hasPlugin("java"))
        val java = project.extensions.getByType(JavaPluginExtension::class.java)
        assertEquals(JavaVersion.VERSION_21, java.sourceCompatibility)
        assertEquals(JavaVersion.VERSION_21, java.targetCompatibility)
        assertEquals("UTF-8", project.compileJavaTask().options.encoding)
    }

    @Test
    fun `javaProject respects custom Java version`() {
        val project = newProject()

        project.javaProject(JavaVersion.VERSION_17)

        val java = project.extensions.getByType(JavaPluginExtension::class.java)
        assertEquals(JavaVersion.VERSION_17, java.sourceCompatibility)
        assertEquals(JavaVersion.VERSION_17, java.targetCompatibility)
    }

    @Test
    fun `javaCompilerArgs adds compiler arguments to JavaCompile tasks`() {
        val project = newProject()
        project.javaProject()

        project.javaCompilerArgs("-parameters", "-Xlint:deprecation")

        val args = project.compileJavaTask().options.compilerArgs
        assertTrue(args.containsAll(listOf("-parameters", "-Xlint:deprecation")), "Compiler args expected, got $args")
    }

    @Test
    fun `jacoco enables coverage reports and finalizes test tasks with report`() {
        val project = newProject()
        project.plugins.apply("java")

        project.jacoco()

        assertTrue(project.plugins.hasPlugin("jacoco"))
        val testTask = project.testTask()
        val finalizedByName = testTask.finalizedBy.getDependencies(testTask).map { it.name }
        assertTrue(finalizedByName.contains("jacocoTestReport"), "test should be finalized by jacocoTestReport: $finalizedByName")

        val report = (project.tasks.getByName("jacocoTestReport") as JacocoReport).reports
        assertTrue(report.html.required.get())
        assertTrue(report.xml.required.get())
        assertTrue(report.csv.required.get())
    }

    @Test
    fun `test helper configures JUnit platform, logging and default integration tag exclusion`() {
        val project = newProject()
        project.plugins.apply("java")

        project.test()

        val testTask = project.testTask()
        val options = testTask.options as JUnitPlatformOptions
        assertEquals(setOf("integration"), options.excludeTags)
        assertTrue(testTask.testLogging.showStandardStreams)
        assertEquals(TestExceptionFormat.FULL, testTask.testLogging.exceptionFormat)
    }

    @Test
    fun `test helper respects custom tags and disabled stacktrace logging`() {
        val project = newProject()
        project.plugins.apply("java")

        project.test(showStacktrace = false, excludeTags = listOf("slow", "integration"))

        val testTask = project.testTask()
        val options = testTask.options as JUnitPlatformOptions
        assertEquals(setOf("slow", "integration"), options.excludeTags)
        assertFalse(testTask.testLogging.showStandardStreams)
    }

    @Test
    fun `service configures group, version, java, repositories, test and jacoco and runs body`() {
        val project = newProject()
        var bodyCalled = false

        project.service(version = "1.0.0") {
            bodyCalled = true
        }

        assertEquals("by.andd3dfx", project.group.toString())
        assertEquals("1.0.0", project.version.toString())
        assertTrue(bodyCalled)
        assertTrue(project.plugins.hasPlugin("java"))
        assertTrue(project.plugins.hasPlugin("jacoco"))
        project.assertStandardRepositories()
        val testTask = project.testTask()
        val finalizedByName = testTask.finalizedBy.getDependencies(testTask).map { it.name }
        assertTrue(finalizedByName.contains("jacocoTestReport"))
    }

    @Test
    fun `service uses root project version by default`() {
        val project = newProject()
        project.version = "2.3.4"

        project.service()

        assertEquals("by.andd3dfx", project.group.toString())
        assertEquals("2.3.4", project.version.toString())
    }

    @Test
    fun `lib configures java, repositories, test and jacoco and uses root project version by default`() {
        val project = newProject()
        project.version = "2.3.4"
        var bodyCalled = false

        project.lib {
            bodyCalled = true
        }

        assertEquals("by.andd3dfx", project.group.toString())
        assertEquals("2.3.4", project.version.toString())
        assertTrue(bodyCalled)
        assertTrue(project.plugins.hasPlugin("java"))
        assertTrue(project.plugins.hasPlugin("jacoco"))
        project.assertStandardRepositories()
        val testTask = project.testTask()
        val finalizedByName = testTask.finalizedBy.getDependencies(testTask).map { it.name }
        assertTrue(finalizedByName.contains("jacocoTestReport"))
    }

    @Test
    fun `lib supports explicit group and version`() {
        val project = newProject()

        project.lib(group = "com.example", version = "0.5.0") {}

        assertEquals("com.example", project.group.toString())
        assertEquals("0.5.0", project.version.toString())
    }

    @Test
    fun `checkstyle uses config from root project directory when file exists`(@TempDir dir: File) {
        val project = newProject(dir = dir)
        val checkstyleConfig = File(dir, "checkstyle/conf.xml").apply {
            parentFile.mkdirs()
            writeText("<module name=\"Checker\"/>")
        }

        project.checkstyle()

        assertTrue(project.plugins.hasPlugin("checkstyle"))
        val extension = project.extensions.getByType(CheckstyleExtension::class.java)
        assertEquals(checkstyleConfig.canonicalFile, extension.configFile.canonicalFile)
        assertEquals(checkstyleConfig.parentFile.canonicalFile, extension.configDirectory.get().asFile.canonicalFile)
    }

    @Test
    fun `checkstyle falls back to buildSrc config when root project has no config`(@TempDir dir: File) {
        val project = newProject(dir = dir)

        project.checkstyle()

        val extension = project.extensions.getByType(CheckstyleExtension::class.java)
        val expected = File(dir, "buildSrc/checkstyle/conf.xml")
        assertEquals(expected.canonicalFile, extension.configFile.canonicalFile)
        assertEquals(expected.parentFile.canonicalFile, extension.configDirectory.get().asFile.canonicalFile)
    }

    @Test
    fun `api configures library project, swagger source dir and swagger code generation dependency`() {
        val project = newProject("api-project")
        project.tasks.register("generateSwaggerCode")
        var bodyCalled = false

        project.api(version = "1.2.3", name = "petstore") {
            bodyCalled = true
        }

        assertEquals("by.andd3dfx", project.group.toString())
        assertEquals("1.2.3", project.version.toString())
        assertTrue(bodyCalled)
        assertTrue(project.plugins.hasPlugin("java"))
        assertTrue(project.plugins.hasPlugin("jacoco"))
        project.assertStandardRepositories()

        val main = project.extensions.getByType(SourceSetContainer::class.java).getByName("main")
        val expectedDir = project.file("${project.layout.buildDirectory}/swagger-code-petstore/src/main/java")
        assertTrue(main.java.srcDirs.contains(expectedDir), "Expected swagger source dir $expectedDir in ${main.java.srcDirs}")

        val compileJava = project.compileJavaTask()
        val dependencies = compileJava.taskDependencies.getDependencies(compileJava).map { it.name }
        assertTrue(dependencies.contains("generateSwaggerCode"), "compileJava should depend on generateSwaggerCode: $dependencies")
    }

    @Test
    fun `api uses explicit group when provided`() {
        val project = newProject("api-project")
        project.tasks.register("generateSwaggerCode")

        project.api(group = "com.example", version = "1.0.0", name = "demo")

        assertEquals("com.example", project.group.toString())
    }
}
