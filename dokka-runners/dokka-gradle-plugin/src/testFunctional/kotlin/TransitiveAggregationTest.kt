/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */
package org.jetbrains.dokka.gradle

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.file.shouldBeADirectory
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.jetbrains.dokka.gradle.internal.DokkaConstants.DOKKA_VERSION
import org.jetbrains.dokka.gradle.utils.*
import org.jetbrains.dokka.gradle.utils.projects.defaultKgpTestVersion
import org.jetbrains.dokka.gradle.utils.projects.initMultiModuleProject
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

class TransitiveAggregationTest : FunSpec({

    context("when the aggregating project declares one subproject") {
        val project = initMultiModuleProject("transitive-aggregation") {
            gradleProperties.dokka.enableTransitiveAggregation = true

            settingsGradleKts += """
                |include(":java-lib", ":java-leaf", ":no-dokka", ":no-dokka-platform", ":test-util")
                |""".trimMargin()

            buildGradleKts = buildGradleKts
                .replace("""dokka(project(":subproject-goodbye"))""", "")

            dir("subproject-hello") {
                buildGradleKts += """
                    |dependencies {
                    |  implementation(project(":subproject-goodbye"))
                    |  implementation(project(":no-dokka"))
                    |  implementation(platform(project(":no-dokka-platform")))
                    |  testImplementation(project(":test-util"))
                    |}
                    |""".trimMargin()
            }

            dir("subproject-goodbye") {
                buildGradleKts += """
                    |dependencies {
                    |  // an explicit target configuration selects a compiled artifact, and must not apply to the Dokka Module
                    |  api(project(path = ":java-lib", configuration = "apiElements"))
                    |}
                    |""".trimMargin()
            }

            dir("java-lib") {
                buildGradleKts = """
                    |plugins {
                    |  `java-library`
                    |  id("org.jetbrains.dokka") version "$DOKKA_VERSION"
                    |}
                    |dependencies {
                    |  implementation(project(":java-leaf"))
                    |}
                    |""".trimMargin()
                createFile("src/main/java/lib/JavaLib.java", "package lib;\n/** A Java library class */\npublic class JavaLib {}\n")
            }

            dir("java-leaf") {
                buildGradleKts = """
                    |plugins {
                    |  `java-library`
                    |  id("org.jetbrains.dokka") version "$DOKKA_VERSION"
                    |}
                    |""".trimMargin()
                createFile("src/main/java/leaf/JavaLeaf.java", "package leaf;\n/** A Java leaf class */\npublic class JavaLeaf {}\n")
            }

            dir("no-dokka") {
                buildGradleKts = """
                    |plugins {
                    |  `java-library`
                    |}
                    |""".trimMargin()
            }

            dir("no-dokka-platform") {
                buildGradleKts = """
                    |plugins {
                    |  `java-platform`
                    |}
                    |""".trimMargin()
            }

            dir("test-util") {
                buildGradleKts = """
                    |plugins {
                    |  kotlin("jvm") version "$defaultKgpTestVersion"
                    |  id("org.jetbrains.dokka") version "$DOKKA_VERSION"
                    |}
                    |""".trimMargin()
                createKotlinFile("src/main/kotlin/TestUtil.kt", "package util\n/** A test utility */\nclass TestUtil\n")
            }
        }

        project.runner
            .addArguments(":dokkaGeneratePublicationHtml", "--stacktrace")
            .forwardOutput()
            .build {
                test("expect the modules of its main project dependencies are aggregated") {
                    project.aggregatedModules().shouldContainExactlyInAnyOrder(
                        "subproject-hello",
                        "subproject-goodbye",
                        "java-lib",
                        "java-leaf",
                    )
                }
            }

        project.runner
            .addArguments(":dokkaGeneratePublicationHtml", "--stacktrace")
            .forwardOutput()
            .build {
                test("expect the configuration cache entry is reused") {
                    output shouldContain "Configuration cache entry reused"
                }
            }
    }

    context("when transitive aggregation is not enabled") {
        val project = initMultiModuleProject("transitive-aggregation-default") {

            buildGradleKts = buildGradleKts
                .replace("""dokka(project(":subproject-goodbye"))""", "")

            dir("subproject-hello") {
                buildGradleKts += """
                    |dependencies {
                    |  implementation(project(":subproject-goodbye"))
                    |}
                    |""".trimMargin()
            }
        }

        project.runner
            .addArguments(":dokkaGeneratePublicationHtml", "--stacktrace")
            .forwardOutput()
            .build {
                test("expect only the declared module is aggregated") {
                    project.aggregatedModules().shouldContainExactlyInAnyOrder("subproject-hello")
                }
            }
    }

    context("when a subproject is excluded from the aggregating project's dokka configuration") {
        val project = initMultiModuleProject("transitive-aggregation-exclude") {
            gradleProperties.dokka.enableTransitiveAggregation = true

            buildGradleKts = buildGradleKts
                .replace("""dokka(project(":subproject-goodbye"))""", "")

            buildGradleKts += """
                |configurations.dokka {
                |  exclude(module = "subproject-goodbye")
                |}
                |""".trimMargin()

            dir("subproject-hello") {
                buildGradleKts += """
                    |dependencies {
                    |  implementation(project(":subproject-goodbye"))
                    |}
                    |""".trimMargin()
            }
        }

        project.runner
            .addArguments(":dokkaGeneratePublicationHtml", "--stacktrace")
            .forwardOutput()
            .build {
                test("expect its module is not aggregated") {
                    project.projectDir.resolve("build/dokka/html/subproject-hello").toFile().shouldBeADirectory()
                    project.projectDir.resolve("build/dokka/html/subproject-goodbye").toFile().exists() shouldBe false
                }
            }
    }

    context("when a subproject depends on two subprojects with the same name and group") {
        val project = initMultiModuleProject("transitive-aggregation-same-name-and-group") {
            gradleProperties.dokka.enableTransitiveAggregation = true

            settingsGradleKts += """
                |include(":a:util", ":b:util")
                |""".trimMargin()

            buildGradleKts = buildGradleKts
                .replace("""dokka(project(":subproject-goodbye"))""", "")

            dir("subproject-hello") {
                buildGradleKts += """
                    |dependencies {
                    |  implementation(project(":a:util"))
                    |  implementation(project(":b:util"))
                    |}
                    |""".trimMargin()
            }

            listOf("a", "b").forEach { parent ->
                dir("$parent/util") {
                    buildGradleKts = """
                        |plugins {
                        |  `java-library`
                        |  id("org.jetbrains.dokka") version "$DOKKA_VERSION"
                        |}
                        |group = "com.example"
                        |""".trimMargin()
                    createFile(
                        "src/main/java/$parent/Util.java",
                        "package $parent;\n/** A utility class */\npublic class Util {}\n"
                    )
                }
            }
        }

        project.runner
            .addArguments(":dokkaGeneratePublicationHtml", "--stacktrace")
            .forwardOutput()
            .build {
                // Gradle identifies a project in a dependency graph by its group and name,
                // see https://github.com/gradle/gradle/issues/847
                test("expect only one of their modules is aggregated") {
                    listOf("a", "b")
                        .filter { project.projectDir.resolve("build/dokka/html/$it/util/index.html").toFile().exists() }
                        .shouldHaveSize(1)
                }
            }
    }

    context("when the Dokka publication of a transitive subproject is disabled") {
        val project = initMultiModuleProject("transitive-aggregation-disabled-publication") {
            gradleProperties.dokka.enableTransitiveAggregation = true

            settingsGradleKts += """
                |include(":java-leaf")
                |""".trimMargin()

            buildGradleKts = buildGradleKts
                .replace("""dokka(project(":subproject-goodbye"))""", "")

            dir("subproject-hello") {
                buildGradleKts += """
                    |dependencies {
                    |  implementation(project(":subproject-goodbye"))
                    |}
                    |""".trimMargin()
            }

            dir("subproject-goodbye") {
                buildGradleKts += """
                    |dependencies {
                    |  implementation(project(":java-leaf"))
                    |}
                    |dokka {
                    |  dokkaPublications.configureEach {
                    |    enabled.set(providers.gradleProperty("goodbyeEnabled").map { it.toBoolean() }.orElse(false))
                    |  }
                    |}
                    |""".trimMargin()
            }

            dir("java-leaf") {
                buildGradleKts = """
                    |plugins {
                    |  `java-library`
                    |  id("org.jetbrains.dokka") version "$DOKKA_VERSION"
                    |}
                    |""".trimMargin()
                createFile("src/main/java/leaf/JavaLeaf.java", "package leaf;\n/** A Java leaf class */\npublic class JavaLeaf {}\n")
            }
        }

        project.runner
            .addArguments(":dokkaGeneratePublicationHtml", "--stacktrace")
            .forwardOutput()
            .build {
                test("expect its module is not aggregated, but its project dependencies are") {
                    project.aggregatedModules().shouldContainExactlyInAnyOrder("subproject-hello", "java-leaf")
                }
            }

        project.runner
            .addArguments(":dokkaGeneratePublicationHtml", "--stacktrace", "-PgoodbyeEnabled=true")
            .forwardOutput()
            .build {
                test("expect its module is aggregated when the publication is enabled") {
                    project.aggregatedModules().shouldContainExactlyInAnyOrder("subproject-hello", "subproject-goodbye", "java-leaf")
                }
            }

        project.runner
            .addArguments(":dokkaGeneratePublicationHtml", "--stacktrace")
            .forwardOutput()
            .build {
                test("expect the module generated by an earlier build is not aggregated") {
                    project.aggregatedModules().shouldContainExactlyInAnyOrder("subproject-hello", "java-leaf")
                }
            }
    }

    context("when the Dokka publication of a declared subproject is disabled, and transitive aggregation is not enabled") {
        val project = initMultiModuleProject("transitive-aggregation-default-disabled-publication") {
            dir("subproject-goodbye") {
                buildGradleKts += """
                    |dokka {
                    |  dokkaPublications.configureEach {
                    |    enabled.set(false)
                    |  }
                    |}
                    |""".trimMargin()
            }
        }

        project.runner
            .addArguments(":dokkaGeneratePublicationHtml", "--stacktrace")
            .forwardOutput()
            .buildAndFail {
                test("expect the missing module is reported") {
                    output shouldContain "missing module-descriptor.json in consolidated Dokka module"
                }
            }
    }

    context("when a subproject has compile-only project dependencies") {
        val project = initMultiModuleProject("transitive-aggregation-compile-only") {
            gradleProperties.dokka.enableTransitiveAggregation = true

            settingsGradleKts += """
                |include(":java-lib", ":java-leaf")
                |""".trimMargin()

            buildGradleKts = buildGradleKts
                .replace("""dokka(project(":subproject-goodbye"))""", "")

            dir("subproject-hello") {
                buildGradleKts += """
                    |dependencies {
                    |  compileOnly(project(":subproject-goodbye"))
                    |  compileOnly(project(":java-lib"))
                    |}
                    |""".trimMargin()
            }

            dir("java-lib") {
                buildGradleKts = """
                    |plugins {
                    |  `java-library`
                    |  id("org.jetbrains.dokka") version "$DOKKA_VERSION"
                    |}
                    |dependencies {
                    |  compileOnlyApi(project(":java-leaf"))
                    |}
                    |""".trimMargin()
                createFile("src/main/java/lib/JavaLib.java", "package lib;\n/** A Java library class */\npublic class JavaLib {}\n")
            }

            dir("java-leaf") {
                buildGradleKts = """
                    |plugins {
                    |  `java-library`
                    |  id("org.jetbrains.dokka") version "$DOKKA_VERSION"
                    |}
                    |""".trimMargin()
                createFile("src/main/java/leaf/JavaLeaf.java", "package leaf;\n/** A Java leaf class */\npublic class JavaLeaf {}\n")
            }
        }

        project.runner
            .addArguments(":dokkaGeneratePublicationHtml", "--stacktrace")
            .forwardOutput()
            .build {
                test("expect their modules are aggregated") {
                    project.aggregatedModules().shouldContainExactlyInAnyOrder(
                        "subproject-hello",
                        "subproject-goodbye",
                        "java-lib",
                        "java-leaf",
                    )
                }
            }
    }

    context("when a subproject observes its dependencies eagerly before declaring them") {
        val project = initMultiModuleProject("transitive-aggregation-eager-listener") {
            gradleProperties.dokka.enableTransitiveAggregation = true

            buildGradleKts = buildGradleKts
                .replace("""dokka(project(":subproject-goodbye"))""", "")

            dir("subproject-hello") {
                buildGradleKts += """
                    |configurations.all {
                    |  dependencies.all { }
                    |}
                    |dependencies {
                    |  implementation(project(":subproject-goodbye"))
                    |}
                    |""".trimMargin()
            }
        }

        project.runner
            .addArguments(":dokkaGeneratePublicationHtml", "--stacktrace")
            .forwardOutput()
            .build {
                test("expect the module of its project dependency is aggregated") {
                    project.aggregatedModules().shouldContainExactlyInAnyOrder(
                        "subproject-hello",
                        "subproject-goodbye",
                    )
                }
            }
    }

    context("when the aggregating project declares one Kotlin Multiplatform subproject") {
        val project = initMultiModuleProject("transitive-aggregation-kmp") {
            gradleProperties.dokka.enableTransitiveAggregation = true

            settingsGradleKts += """
                |include(":kmp-app", ":kmp-lib", ":kmp-compile-only")
                |""".trimMargin()

            buildGradleKts = buildGradleKts
                .replace("""dokka(project(":subproject-hello"))""", """dokka(project(":kmp-app"))""")
                .replace("""dokka(project(":subproject-goodbye"))""", "")

            dir("kmp-app") {
                buildGradleKts = """
                    |plugins {
                    |  kotlin("multiplatform")
                    |  id("org.jetbrains.dokka") version "$DOKKA_VERSION"
                    |}
                    |kotlin {
                    |  jvm()
                    |  sourceSets {
                    |    commonMain.dependencies {
                    |      implementation(project(":kmp-lib"))
                    |      compileOnly(project(":kmp-compile-only"))
                    |    }
                    |    commonTest.dependencies {
                    |      implementation(project(":subproject-hello"))
                    |    }
                    |  }
                    |}
                    |""".trimMargin()
                createKotlinFile("src/commonMain/kotlin/KmpApp.kt", "package app\n/** A common class */\nclass KmpApp\n")
            }

            dir("kmp-lib") {
                buildGradleKts = """
                    |plugins {
                    |  kotlin("multiplatform")
                    |  id("org.jetbrains.dokka") version "$DOKKA_VERSION"
                    |}
                    |kotlin {
                    |  jvm()
                    |}
                    |""".trimMargin()
                createKotlinFile("src/commonMain/kotlin/KmpLib.kt", "package lib\n/** A common class */\nclass KmpLib\n")
            }

            dir("kmp-compile-only") {
                buildGradleKts = """
                    |plugins {
                    |  kotlin("multiplatform")
                    |  id("org.jetbrains.dokka") version "$DOKKA_VERSION"
                    |}
                    |kotlin {
                    |  jvm()
                    |}
                    |""".trimMargin()
                createKotlinFile("src/commonMain/kotlin/KmpCompileOnly.kt", "package compileonly\n/** A common class */\nclass KmpCompileOnly\n")
            }
        }

        project.runner
            .addArguments(":dokkaGeneratePublicationHtml", "--stacktrace")
            .forwardOutput()
            .build {
                test("expect the modules of its commonMain project dependencies are aggregated") {
                    project.aggregatedModules().shouldContainExactlyInAnyOrder("kmp-app", "kmp-lib", "kmp-compile-only")
                }
            }
    }

    // AGP 9 requires Gradle 9.1+ and JDK 17+, see AndroidIntersectedSourceRootsErrorTest
    val usesJava17 = System.getProperty("java.specification.version").substringAfter("1.").toInt() >= 17

    if (usesJava17) context("when the aggregating project declares one Android subproject with built-in Kotlin") {
        val project = gradleKtsProjectTest("transitive-aggregation-android") {
            gradleProperties.dokka.enableTransitiveAggregation = true

            settingsGradleKts += """
                |include(":android-lib", ":core")
                |""".trimMargin()

            buildGradleKts = """
                |plugins {
                |  id("com.android.library") version "9.0.1" apply false
                |  id("org.jetbrains.dokka") version "$DOKKA_VERSION"
                |}
                |dependencies {
                |  dokka(project(":android-lib"))
                |}
                |""".trimMargin()

            dir("android-lib") {
                buildGradleKts = """
                    |plugins {
                    |  id("com.android.library")
                    |  id("org.jetbrains.dokka")
                    |}
                    |android {
                    |  compileSdk = 34
                    |  namespace = "dokka.test.android.lib"
                    |}
                    |dependencies {
                    |  implementation(project(":core"))
                    |}
                    |""".trimMargin()
                createKotlinFile("src/main/kotlin/AndroidLib.kt", "package androidlib\n/** An Android class */\nclass AndroidLib\n")
            }

            dir("core") {
                buildGradleKts = """
                    |plugins {
                    |  `java-library`
                    |  id("org.jetbrains.dokka")
                    |}
                    |""".trimMargin()
                createFile("src/main/java/core/Core.java", "package core;\n/** A core class */\npublic class Core {}\n")
            }
        }

        project.runner
            .withGradleVersion("9.1.0")
            .addArguments(":dokkaGeneratePublicationHtml", "--stacktrace")
            .forwardOutput()
            .build {
                test("expect the module of its implementation project dependency is aggregated") {
                    project.aggregatedModules().shouldContainExactlyInAnyOrder("android-lib", "core")
                }
            }
    }
})

private fun GradleProjectTest.aggregatedModules(): List<String> =
    projectDir.resolve("build/dokka/html")
        .listDirectoryEntries()
        .filter { it.isDirectory() && it.resolve("index.html").toFile().exists() }
        .map { it.name }
