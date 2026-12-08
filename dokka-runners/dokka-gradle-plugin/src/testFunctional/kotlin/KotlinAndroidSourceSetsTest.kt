/*
 * Copyright 2014-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */
package org.jetbrains.dokka.gradle

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.jetbrains.dokka.gradle.internal.DokkaConstants.DOKKA_VERSION
import org.jetbrains.dokka.gradle.utils.*

/**
 * KGP 2.5.0 reports an error when `kotlin.sourceSets` is read from a `kotlin("android")` project (KT-74451).
 */
class KotlinAndroidSourceSetsTest : FunSpec({
    // AGP 8.x supports the default Gradle version of the Dokka project, but requires JDK 17.
    val javaVersion = when (val specVersion = System.getProperty("java.specification.version")) {
        "1.8" -> 8
        else -> specVersion.toInt()
    }
    val usesJava17 = javaVersion >= 17

    listOf("2.4.0", "2.5.0").forEach { kotlinVersion ->
        test("kotlin android project with KGP $kotlinVersion").config(enabled = usesJava17) {
            val project = initKotlinAndroidProject(kotlinVersion)

            project.runner
                .addArguments(
                    ":printDokkaSourceSetNames",
                    ":dokkaGeneratePublicationHtml",
                    "--rerun-tasks",
                    "--stacktrace",
                )
                .forwardOutput()
                .build {
                    output shouldNotContain "sourceSets collection in Kotlin Android is deprecated"
                    val names = output.lineSequence()
                        .single { it.startsWith("DOKKA_SOURCE_SETS=") }
                        .removePrefix("DOKKA_SOURCE_SETS=")
                    names shouldBe listOf(
                        "androidTest", "androidTestDebug", "androidTestRelease", "debug", "debugAndroidTest",
                        "debugUnitTest", "main", "release", "releaseUnitTest", "test", "testDebug",
                        "testFixtures", "testFixturesDebug", "testFixturesRelease", "testRelease",
                    ).joinToString(",")
                    output shouldContain "BUILD SUCCESSFUL"
                }
        }
    }
})

private fun initKotlinAndroidProject(kotlinVersion: String): GradleProjectTest =
    gradleKtsProjectTest("kotlin-android-project-$kotlinVersion") {
        buildGradleKts = """
            |plugins {
            |    id("com.android.library") version "8.13.0"
            |    kotlin("android") version "$kotlinVersion"
            |    id("org.jetbrains.dokka") version "$DOKKA_VERSION"
            |}
            |android {
            |    compileSdk = 34
            |    namespace = "dokka.test.kotlin.android.project"
            |    compileOptions {
            |        sourceCompatibility = JavaVersion.VERSION_17
            |        targetCompatibility = JavaVersion.VERSION_17
            |    }
            |}
            |kotlin {
            |    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
            |}
            |tasks.register("printDokkaSourceSetNames") {
            |    val names = dokka.dokkaSourceSets.names
            |    doLast { println("DOKKA_SOURCE_SETS=" + names.sorted().joinToString(",")) }
            |}
            |""".trimMargin()

        dir("src/main/kotlin") {
            createKotlinFile(
                "MyClass.kt",
                """
                |/** A class that should be documented. */
                |class MyClass
                |""".trimMargin()
            )
        }
    }
