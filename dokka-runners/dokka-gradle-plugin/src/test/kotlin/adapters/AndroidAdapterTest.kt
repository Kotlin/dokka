/*
 * Copyright 2014-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */
package org.jetbrains.dokka.gradle.adapters

import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withData
import io.kotest.matchers.shouldBe

class AndroidAdapterTest : FunSpec({

    context("agpMajorVersion") {
        withData(
            "7.4.2" to 7,
            "8.13.0" to 8,
            "9.0.0" to 9,
            "9.1.0-alpha01" to 9,
            "10.0.0" to 10,
            "not-found" to null,
            "" to null,
        ) { (agpVersion, expected) ->
            agpMajorVersion(agpVersion) shouldBe expected
        }
    }
})
