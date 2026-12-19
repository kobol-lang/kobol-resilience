import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.javadoc.Javadoc
import org.gradle.api.tasks.testing.Test
import org.gradle.external.javadoc.StandardJavadocDocletOptions
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JavaToolchainService
import java.util.zip.ZipFile

plugins {
    `java-library`
    `maven-publish`
}

group = "org.kobol-lang.resilience"
// Version inherited from root kobolVersion.

description = "Resilience4j 2.4 implementation of the Kobol resilience contracts."

val javaRelease = 17
val maxBytecodeMajor = 61
val expectedResilience4j = "2.4.0"

dependencies {
    api(project(":kobol-resilience-core"))
    implementation(platform(libs.resilience4j.bom))
    implementation(libs.resilience4j.retry)
    implementation(libs.resilience4j.circuitbreaker)
    implementation(libs.resilience4j.bulkhead)
    implementation(libs.resilience4j.timelimiter)

    testImplementation(platform(libs.junit6.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
    withSourcesJar()
    withJavadocJar()
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(javaRelease)
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Xlint:-options", "-Werror"))
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

tasks.withType<Javadoc>().configureEach {
    options.encoding = "UTF-8"
    if (JavaVersion.current().isJava9Compatible) {
        (options as StandardJavadocDocletOptions).addBooleanOption("Xdoclint:none", true)
    }
}

val toolchains = extensions.getByType<JavaToolchainService>()

fun launcher(version: Int) = toolchains.launcherFor {
    languageVersion.set(JavaLanguageVersion.of(version))
}

tasks.named<Test>("test") {
    javaLauncher.set(launcher(javaRelease))
}

val extraTestTasks = listOf(21).map { jvm ->
    tasks.register<Test>("testJava$jvm") {
        description = "Run the Resilience4j adapter tests on Java $jvm."
        group = "verification"
        val sourceSets = project.extensions.getByType<SourceSetContainer>()
        testClassesDirs = sourceSets.getByName("test").output.classesDirs
        classpath = sourceSets.getByName("test").runtimeClasspath
        javaLauncher.set(launcher(jvm))
    }
}

tasks.register("verifyBytecode") {
    description = "Fail if any shipped class exceeds the Java 17 bytecode floor."
    group = "verification"
    dependsOn(tasks.named("classes"))

    doLast {
        val dirs = project.extensions.getByType<SourceSetContainer>()
            .getByName("main")
            .output
            .classesDirs
        val classFiles = dirs.files.flatMap { dir ->
            if (!dir.exists()) {
                emptyList()
            } else {
                dir.walkTopDown().filter { it.isFile && it.extension == "class" }.toList()
            }
        }

        check(classFiles.isNotEmpty()) { "No compiled classes found in ${project.name}." }

        classFiles.forEach { file ->
            check(file.name != "module-info.class") {
                "module-info.class is not allowed: $file"
            }

            val bytes = file.readBytes()
            check(bytes.size >= 8) { "Truncated class file: $file" }
            check(
                bytes[0] == 0xCA.toByte() &&
                    bytes[1] == 0xFE.toByte() &&
                    bytes[2] == 0xBA.toByte() &&
                    bytes[3] == 0xBE.toByte()
            ) { "Bad class magic: $file" }

            val major = (bytes[6].toInt() and 0xFF) * 256 + (bytes[7].toInt() and 0xFF)
            check(major <= maxBytecodeMajor) {
                "$file has major $major; ${project.name} requires $maxBytecodeMajor or lower."
            }
        }

        println("${project.name}: bytecode gate passed (${classFiles.size} classes, major <= $maxBytecodeMajor).")
    }
}

tasks.register("verifyDependencies") {
    description = "Fail if the adapter resolves an unexpected stack or a wrong Resilience4j version."
    group = "verification"

    doLast {
        val ids = configurations.getByName("runtimeClasspath")
            .resolvedConfiguration
            .resolvedArtifacts
            .map { it.moduleVersion.id }

        val forbidden = ids.filter { id ->
            id.group.startsWith("org.springframework") ||
                id.group.startsWith("org.jetbrains.kotlin") ||
                id.group.startsWith("ru.nsk") ||
                id.group == "io.opentelemetry" ||
                id.group == "jakarta.persistence" ||
                id.group.startsWith("org.hibernate") ||
                id.group.startsWith("org.kobol-lang.data") ||
                id.group.startsWith("org.kobol-lang.rules") ||
                id.group.startsWith("org.kobol-lang.observe") ||
                id.group.startsWith("org.kobol-lang.api")
        }
        check(forbidden.isEmpty()) {
            "${project.name} has forbidden runtime dependencies: $forbidden"
        }

        val resilience4j = ids.filter { it.group == "io.github.resilience4j" }
        check(resilience4j.isNotEmpty()) {
            "${project.name} must resolve the Resilience4j modules."
        }
        val wrongVersion = resilience4j.filter { it.version != expectedResilience4j }
        check(wrongVersion.isEmpty()) {
            "All Resilience4j modules must resolve $expectedResilience4j; found $wrongVersion."
        }
        val required = setOf(
            "resilience4j-core",
            "resilience4j-retry",
            "resilience4j-circuitbreaker",
            "resilience4j-bulkhead",
            "resilience4j-timelimiter"
        )
        val missing = required - resilience4j.map { it.name }.toSet()
        check(missing.isEmpty()) {
            "${project.name} is missing Resilience4j modules: $missing"
        }

        val core = ids.filter {
            it.group == "org.kobol-lang.resilience" && it.name == "kobol-resilience-core"
        }
        check(core.size == 1) {
            "${project.name} must resolve exactly one kobol-resilience-core: $core"
        }

        println("${project.name}: dependency gate passed (Resilience4j $expectedResilience4j).")
    }
}

tasks.register("verifyJarContents") {
    description = "Fail if the module jar contains forbidden entries."
    group = "verification"
    dependsOn(tasks.named("jar"))

    doLast {
        val archive = tasks.named<Jar>("jar").get().archiveFile.get().asFile
        check(archive.isFile) { "Jar not found: $archive" }

        val forbidden = ZipFile(archive).use { zip ->
            zip.entries().asSequence()
                .map { it.name }
                .filter { name ->
                    name.startsWith("org/springframework/") ||
                        name.startsWith("kotlin/") ||
                        name.startsWith("ru/nsk/") ||
                        name == "module-info.class"
                }
                .toList()
        }

        check(forbidden.isEmpty()) {
            "${project.name} jar has forbidden entries: $forbidden"
        }
        println("${project.name}: jar content gate passed.")
    }
}

tasks.named("check") {
    dependsOn(extraTestTasks)
    dependsOn("verifyBytecode", "verifyDependencies", "verifyJarContents")
}

tasks.named<Jar>("jar") {
    manifest {
        attributes("Automatic-Module-Name" to "org.kobol_lang.resilience.resilience4j")
    }
}

extensions.configure<PublishingExtension> {
    publications {
        create<MavenPublication>("mavenJava") {
            from(components["java"])
        }
    }
}
