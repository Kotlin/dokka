/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */
package org.jetbrains.dokka.gradle.dependencies

import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.model.ObjectFactory
import org.jetbrains.dokka.gradle.DokkaBasePlugin.Companion.DOKKA_CONFIGURATION_NAME
import org.jetbrains.dokka.gradle.DokkaBasePlugin.Companion.DOKKA_GENERATOR_PLUGINS_CONFIGURATION_NAME
import org.jetbrains.dokka.gradle.internal.INTERNAL_CONF_DESCRIPTION_TAG
import org.jetbrains.dokka.gradle.internal.INTERNAL_CONF_NAME_TAG
import org.jetbrains.dokka.gradle.internal.InternalDokkaGradlePluginApi
import org.jetbrains.dokka.gradle.internal.PluginFeaturesService
import org.jetbrains.dokka.gradle.internal.PluginFeaturesService.Companion.pluginFeaturesService
import org.jetbrains.dokka.gradle.internal.declarable


/**
 * Root [Configuration] for fetching all types of Dokka files from other subprojects.
 */
@InternalDokkaGradlePluginApi
class BaseDependencyManager(
    project: Project,
    objects: ObjectFactory,
) {

    internal val baseAttributes: BaseAttributes = BaseAttributes(objects = objects)

    val declaredDependencies: Configuration =
        project.configurations.create(DOKKA_CONFIGURATION_NAME) {
            description = "Fetch all Dokka files from all configurations in other subprojects."
            declarable()
        }

    /**
     * The project dependencies of this project's published compilations.
     *
     * They are added to the Dokka Module variants of this project,
     * so a project that aggregates this project also collects their Dokka Modules.
     *
     * `null` if [PluginFeaturesService.enableTransitiveAggregation] is disabled.
     */
    internal val transitiveProjectDependencies: Configuration? =
        if (project.pluginFeaturesService.enableTransitiveAggregation.get()) {
            project.configurations.create("${DOKKA_CONFIGURATION_NAME}TransitiveProjects${INTERNAL_CONF_NAME_TAG}") {
                description =
                    "$INTERNAL_CONF_DESCRIPTION_TAG Project dependencies of the published compilations, shared with projects that aggregate this project."
                declarable()
            }
        } else {
            null
        }

    val dokkaGeneratorPlugins: Configuration =
        project.configurations.create(DOKKA_GENERATOR_PLUGINS_CONFIGURATION_NAME) {
            description = "Dokka Plugins classpath, that will be used by all formats."
            declarable()
        }
}
