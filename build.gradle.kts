import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.plugins.signing.SigningExtension

plugins {
    base
}

allprojects {
    group = "org.kobol-lang.resilience"
    version = property("kobolVersion") as String

    repositories {
        mavenCentral()
    }
}

subprojects {
    apply(plugin = "java-library")
    apply(plugin = "maven-publish")
    apply(plugin = "signing")

    extensions.configure<PublishingExtension> {
        publications.withType<MavenPublication>().configureEach {
            pom {
                name.set("${project.group}:${project.name}")
                description.set(project.description ?: "Kobol resilience capability module.")
                url.set("https://kobol-lang.org/")
                licenses {
                    license {
                        name.set("Eclipse Public License - v 2.0")
                        url.set("https://www.eclipse.org/legal/epl-2.0/")
                    }
                }
                developers {
                    developer {
                        id.set("mrtinkz")
                        name.set("Kobol Lang")
                        url.set("https://github.com/mrtinkz")
                    }
                }
                scm {
                    url.set("https://github.com/kobol-lang/kobol-resilience")
                    connection.set(
                        "scm:git:git://github.com/kobol-lang/kobol-resilience.git",
                    )
                    developerConnection.set(
                        "scm:git:ssh://git@github.com/kobol-lang/kobol-resilience.git",
                    )
                }
            }
        }
    }

    extensions.configure<JavaPluginExtension> {
        withSourcesJar()
        withJavadocJar()
    }

    val signingKey = providers.gradleProperty("signingInMemoryKey").orNull
    val signingPassword = providers.gradleProperty("signingInMemoryKeyPassword").orNull
    if (!signingKey.isNullOrBlank()) {
        extensions.configure<SigningExtension> {
            useInMemoryPgpKeys(
                providers.gradleProperty("signingInMemoryKeyId").orNull,
                signingKey,
                signingPassword,
            )
            sign(extensions.getByType<PublishingExtension>().publications)
        }
    }
}

tasks.register("verifyBytecode") {
    group = "verification"
    description = "Run resilience tests and bytecode gates."
    dependsOn(subprojects.map { it.tasks.named("check") })
}
