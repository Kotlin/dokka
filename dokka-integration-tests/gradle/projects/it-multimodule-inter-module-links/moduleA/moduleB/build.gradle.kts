/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */


plugins {
    kotlin("jvm")
    id("org.jetbrains.dokka")
}

tasks.withType<@Suppress("DEPRECATION_ERROR") org.jetbrains.dokka.gradle.DokkaTask>().configureEach {
    moduleName.set("!Module B!")
    dokkaSourceSets.configureEach {
        includes.from("Module.md")
    }
}
