/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */
package org.jetbrains.dokka.gradle

import io.kotest.core.spec.style.FunSpec
import io.kotest.core.spec.style.scopes.FunSpecContainerScope
import io.kotest.matchers.resource.resourceAsString
import org.gradle.testkit.runner.TaskOutcome.SUCCESS
import org.intellij.lang.annotations.Language
import org.jetbrains.dokka.gradle.internal.DokkaConstants.DOKKA_VERSION
import org.jetbrains.dokka.gradle.utils.*
import org.jetbrains.dokka.gradle.utils.GradleProjectTest.Companion.settingsRepositories
import org.jetbrains.dokka.gradle.utils.projects.initMultiModuleProject
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.writeText
import kotlin.test.assertEquals

/**
 * Test the Kotlin DSL accessors that Gradle generates.
 *
 * These accessors are part of Dokka's public ABI, and any modifications could break build scripts.
 * These tests are similar to the BCV API Dump checks.
 */
class KotlinDslAccessorsTest : FunSpec({

    context("Kotlin DSL generated accessors") {
        val project = initMultiModuleProject("KotlinDslAccessorsTest") {
            gradleProperties {
                // kotlinDslAccessorsReport is not CC compatible
                // https://github.com/gradle/gradle/issues/28144
                gradle.configurationCache = false
                gradle.isolatedProjects = false
                gradle.buildCache = false
            }
        }

        /**
         * Verify the current accessors match the dumped accessors.
         *
         * If this test is failing after intentional changes then update the dump file.
         * (The test assertion messages contains links to files containing the actual and expected accessors,
         * so copy the actual accessors to the expected.)
         */
        suspend fun FunSpecContainerScope.testKotlinDslAccessors(
            actualAccessors: GeneratedDokkaAccessors,
            @Language("file-reference")
            expected: String,
        ) {
            test("generated from project ${actualAccessors.projectPath} should match $expected") {

                val expectedAccessors = resourceAsString(expected)

                assertEquals(
                    expected = expectedAccessors.trim(),
                    actual = actualAccessors.joined.trim(),
                    message = """
                        Task ${actualAccessors.projectPath} generated unexpected accessors.
                           Actual:   ${actualAccessors.file.toUri()}
                           Expected: ${Path("./src/testFunctional/resources/$expected").toUri()}
                        """.trimIndent()
                )
            }
        }

        context("default accessors") {
            testKotlinDslAccessors(
                actualAccessors = project.generateDokkaAccessors(projectPath = ":"),
                expected = "/KotlinDslAccessorsTest/root-project.txt",
            )
            testKotlinDslAccessors(
                actualAccessors = project.generateDokkaAccessors(projectPath = ":subproject-hello"),
                expected = "/KotlinDslAccessorsTest/subproject-hello.txt",
            )
            testKotlinDslAccessors(
                actualAccessors = project.generateDokkaAccessors(projectPath = ":subproject-goodbye"),
                expected = "/KotlinDslAccessorsTest/subproject-goodbye.txt",
            )
        }

        context("v2 migration helpers") {
            testKotlinDslAccessors(
                actualAccessors = project.generateDokkaV2MigrationHelpersAccessors(":"),
                expected = "/KotlinDslAccessorsTest/root-project-v2-migration-helpers.txt",
            )
            testKotlinDslAccessors(
                actualAccessors = project.generateDokkaV2MigrationHelpersAccessors(":subproject-hello"),
                expected = "/KotlinDslAccessorsTest/subproject-hello-v2-migration-helpers.txt",
            )
            testKotlinDslAccessors(
                actualAccessors = project.generateDokkaV2MigrationHelpersAccessors(":subproject-goodbye"),
                expected = "/KotlinDslAccessorsTest/subproject-goodbye-v2-migration-helpers.txt",
            )
        }
    }

    context("when project has Dokka buildSrc convention") {
        val project = initProjectWithBuildSrcConvention()

        test("DGP DSL accessors do not trigger compilation warnings") {
            project
                .runner
                .forwardOutput()
                .addArguments(
                    ":clean",
                    ":compileKotlin",
                    "--project-dir", "buildSrc",
                    "--rerun-tasks",
                )
                .build {
                    shouldHaveTaskWithOutcome(":compileKotlin", SUCCESS)
                }
        }
    }

    /**
     * When Gradle generates accessors for a precompiled script plugin, it uses a temporary project
     * that can't access the main build's Gradle properties.
     * DGP discovers the plugin mode flag manually (see `PluginFeaturesService.configureParamsDuringAccessorsGeneration`),
     * and falls back to the default plugin mode if it can't find the flag.
     */
    context("when buildSrc convention plugin uses DGP accessors") {

        fun GradleProjectTest.compileBuildSrc() =
            runner
                .forwardOutput()
                .addArguments(
                    ":compileKotlin",
                    "--project-dir", "buildSrc",
                    "--rerun-tasks",
                )

        context("and the plugin mode flag is not set") {

            test("V2 accessors should be generated") {
                val project = initProjectWithBuildSrcConvention(
                    projectName = "accessors-default-mode-v2",
                    conventionPluginBody = """
                        |dokka {
                        |  moduleName.set("custom-module-name")
                        |}
                        |
                        |tasks.dokkaGenerate {
                        |  description = "custom description"
                        |}
                        """.trimMargin(),
                )

                project.compileBuildSrc().build {
                    shouldHaveTaskWithOutcome(":compileKotlin", SUCCESS)
                }
            }

            test("V1 migration helper accessors should not be generated") {
                val project = initProjectWithBuildSrcConvention(
                    projectName = "accessors-default-mode-no-v1-helpers",
                    conventionPluginBody = """
                        |tasks.dokkaHtml {
                        |  description = "custom description"
                        |}
                        """.trimMargin(),
                )

                project.compileBuildSrc().buildAndFail {
                    output.shouldContainAnyOf(
                        "Unresolved reference: dokkaHtml", // K1
                        "Unresolved reference 'dokkaHtml'.", // K2
                    )
                }
            }
        }

        context("and V2EnabledWithHelpers is set in the root gradle.properties") {
            test("V1 migration helper accessors should be generated") {
                val project = initProjectWithBuildSrcConvention(
                    projectName = "accessors-v2-with-helpers",
                    conventionPluginBody = """
                        |tasks.dokkaHtml {
                        |  description = "custom description"
                        |}
                        """.trimMargin(),
                ) {
                    gradleProperties {
                        dokka {
                            pluginMode = "V2EnabledWithHelpers"
                        }
                    }
                }

                project.compileBuildSrc().build {
                    shouldHaveTaskWithOutcome(":compileKotlin", SUCCESS)
                }
            }
        }
    }
})


private fun initProjectWithBuildSrcConvention(
    projectName: String = "kotlin-dsl-accessors-test",
    conventionPluginBody: String = "",
    config: GradleProjectTest.() -> Unit = {},
): GradleProjectTest {
    return gradleKtsProjectTest(projectName) {

        buildGradleKts = """
            |plugins {
            |  base
            |  id("dokka-convention")
            |}
            |
            """.trimMargin()

        dir("buildSrc") {
            buildGradleKts = """
                |plugins {
                |  `kotlin-dsl`
                |}
                |
                |dependencies {
                |  implementation("org.jetbrains.dokka:dokka-gradle-plugin:$DOKKA_VERSION")
                |}
                |
                |kotlin {
                |  compilerOptions {
                |    allWarningsAsErrors.set(true)
                |  }
                |}
                |
                """.trimMargin()

            settingsGradleKts = """
                |rootProject.name = "buildSrc"
                |
                |${settingsRepositories()}
                |
                """.trimMargin()

            createKtsFile(
                "src/main/kotlin/dokka-convention.gradle.kts",
                """
                |plugins {
                |  id("org.jetbrains.dokka")
                |}
                |
                |$conventionPluginBody
                |
                """.trimMargin()
            )
        }

        config()
    }
}


private class GeneratedDokkaAccessors(
    val projectPath: String,
    val list: List<String>,
    projectDir: Path,
) {
    val joined: String = list.joinToString(separator = "\n\n", postfix = "\n")

    val file: Path = projectDir.resolve("dokka-accessors-${System.currentTimeMillis()}.txt").apply {
        writeText(joined)
    }
}

/**
 * Specifically extract the V2 migration helpers.
 */
private fun GradleProjectTest.generateDokkaV2MigrationHelpersAccessors(
    projectPath: String,
): GeneratedDokkaAccessors {
    val accessorsWithoutV2Helpers = generateDokkaAccessors(
        projectPath = projectPath,
        enableV2MigrationHelpers = false,
    ).list

    val accessorsWithV2Helpers = generateDokkaAccessors(
        projectPath = projectPath,
        enableV2MigrationHelpers = true,
    ).list

    val v2Helpers = accessorsWithV2Helpers - accessorsWithoutV2Helpers.toSet()

    return GeneratedDokkaAccessors(
        projectPath = projectPath,
        list = v2Helpers,
        projectDir = projectDir
    )
}

/**
 * Generate Kotlin DSL Accessors by running `:kotlinDslAccessorsReport` in [projectPath].
 *
 * @returns Dokka-specific accessors, and a file of all accessors (to be used in assertion failure messages.)
 */
private fun GradleProjectTest.generateDokkaAccessors(
    projectPath: String,
    enableV2MigrationHelpers: Boolean = false,
): GeneratedDokkaAccessors {

    gradleProperties {
        dokka {
            pluginMode = if (enableV2MigrationHelpers) "V2EnabledWithHelpers" else "V2Enabled"
        }
    }

    runner
        .addArguments(
            buildList {
                add(org.gradle.util.Path.path(projectPath).relativePath("kotlinDslAccessorsReport").toString())
                add("--quiet")
            }
        )
        .build {
            val dokkaAccessors = splitDslAccessors(output)
                .filter { it.contains("dokka", ignoreCase = true) }

            return GeneratedDokkaAccessors(
                projectPath = projectPath,
                list = dokkaAccessors,
                projectDir = projectDir,
            )
        }
}

/**
 * Gradle dumps the generated Kotlin DSL accessors to output.
 * This function splits them into individual sections, so they can be individually filtered.
 *
 * The accessors always have KDoc, and end with a blank line.
 */
private fun splitDslAccessors(
    output: String,
): List<String> {
    return output.lineSequence()
        .fold(ArrayDeque<StringBuilder>()) { acc, line ->

            if (acc.isEmpty() && line.isBlank()) {
                // no section started yet, ignore the preceding whitespace
            } else {
                if (line.trim() == "/**") {
                    // start a new section
                    acc.addLast(StringBuilder())
                } else if (acc.isEmpty()) {
                    // Somehow a section starts without KDoc...
                    // Unexpected. But let's be lenient.
                    acc.addLast(StringBuilder())
                }

                acc.last().appendLine(line)
            }

            acc
        }
        .map {
            it.toString()
                .trimIndent()
                .substringAfter("*/") // remove KDoc, it's not relevant.
                .trim()
        }
        .distinct()
        .sorted()
}
