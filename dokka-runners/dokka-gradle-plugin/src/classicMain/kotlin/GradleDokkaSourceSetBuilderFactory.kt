/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.dokka.gradle

import org.gradle.api.NamedDomainObjectFactory

@Suppress("ObjectLiteralToLambda") // Will fail at runtime in Gradle versions <= 6.6
@Deprecated(DOKKA_V1_DEPRECATION_MESSAGE, level = DeprecationLevel.ERROR)
fun @Suppress("DEPRECATION_ERROR") AbstractDokkaTask.gradleDokkaSourceSetBuilderFactory()
        : NamedDomainObjectFactory<@Suppress("DEPRECATION_ERROR") GradleDokkaSourceSetBuilder> =
    NamedDomainObjectFactory { name ->
        @Suppress("DEPRECATION_ERROR")
        GradleDokkaSourceSetBuilder(name, project, DokkaSourceSetIdFactory())
    }
