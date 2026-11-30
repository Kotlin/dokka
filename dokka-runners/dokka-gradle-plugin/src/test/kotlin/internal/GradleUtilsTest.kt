/*
 * Copyright 2014-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */
package org.jetbrains.dokka.gradle.internal

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.gradle.api.attributes.Attribute
import org.gradle.testfixtures.ProjectBuilder

class GradleUtilsTest : FunSpec({

    context("AttributeContainer.get") {
        val project = ProjectBuilder.builder().build()

        test("expect value of present attribute is returned") {
            val attributes = project.configurations.create("present").attributes
            attributes.attribute(Attribute.of("foo", String::class.java), "bar")

            attributes[Attribute.of("foo", String::class.java)] shouldBe "bar"
        }

        test("expect null when attribute is absent") {
            val attributes = project.configurations.create("absent").attributes
            attributes.attribute(Attribute.of("other", String::class.java), "bar")

            attributes[Attribute.of("foo", String::class.java)] shouldBe null
        }

        test("expect null when an attribute with the same name has a different type") {
            val attributes = project.configurations.create("differentType").attributes
            attributes.attribute(Attribute.of("foo", Integer::class.java), 123 as Integer)
            // an unrelated attribute with the same type as the requested attribute
            attributes.attribute(Attribute.of("other", String::class.java), "bar")

            attributes[Attribute.of("foo", String::class.java)] shouldBe null
        }
    }
})
