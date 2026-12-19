import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.javadoc.Javadoc
import org.gradle.api.tasks.testing.Test
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.external.javadoc.StandardJavadocDocletOptions
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JavaToolchainService
import java.util.zip.ZipFile

plugins {
    `java-library`
    `maven-publish`
}

// Capability modules version independently from the compiler artifact.
group = "org.kobol-lang.resilience"
// Version inherited from root kobolVersion.

description = "Vendor-neutral retry, timeout, circuit breaker, and bulkhead contracts for Kobol resilience adapters."

val javaRelease = 8
val maxBytecodeMajor = 52

dependencies {
    testImplementation(platform(libs.junit5.bom))
    testImplementation(libs.junit5.jupiter)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java {
    toolchain {
        // Compile on a modern JDK with --release 8 so the contract module cannot
        // use an API that is missing on the Java 8 floor.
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

val extraTestTasks = listOf(17, 21).map { jvm ->
    tasks.register<Test>("testJava$jvm") {
        description = "Run the resilience contract tests on Java $jvm."
        group = "verification"
        val sourceSets = project.extensions.getByType<SourceSetContainer>()
        testClassesDirs = sourceSets.getByName("test").output.classesDirs
        classpath = sourceSets.getByName("test").runtimeClasspath
        javaLauncher.set(launcher(jvm))
    }
}

tasks.register("verifyBytecode") {
    description = "Fail if any shipped class exceeds the Java 8 bytecode floor."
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

        val vendorReferences = classFiles.filter { file ->
            file.readBytes()
                .toString(Charsets.ISO_8859_1)
                .contains("io/github/resilience4j")
        }
        check(vendorReferences.isEmpty()) {
            "${project.name} must not reference Resilience4j types: $vendorReferences"
        }
        println("${project.name}: vendor boundary gate passed (no Resilience4j reference).")
    }
}

tasks.register("verifyDependencies") {
    description = "Fail if the Java 8 contracts resolve any external runtime dependency."
    group = "verification"

    doLast {
        val ids = configurations.getByName("runtimeClasspath")
            .resolvedConfiguration
            .resolvedArtifacts
            .map { it.moduleVersion.id }

        check(ids.isEmpty()) {
            "${project.name} must have no external runtime dependency: $ids"
        }
        println("${project.name}: dependency gate passed (empty runtime graph).")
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
        attributes("Automatic-Module-Name" to "org.kobol_lang.resilience.core")
    }
}

extensions.configure<PublishingExtension> {
    publications {
        create<MavenPublication>("mavenJava") {
            from(components["java"])
        }
    }
}
