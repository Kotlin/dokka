[//]: # (title: Migrate to Dokka Gradle plugin v2)

> This page is only relevant if you are using DGPv1 and want to migrate to DGPv2. Starting from Dokka 2.1.0, DGP v2 is enabled by default.
> If you are using Dokka 2.1.0 or later,
> you can skip this page and go directly to the [Dokka Gradle docs](dokka-gradle.md).
>
{style="note"}

The Dokka Gradle plugin (DGP) is a tool for generating comprehensive API documentation for Kotlin projects built with Gradle.

DGP seamlessly processes both Kotlin's KDoc comments and Java's Javadoc comments to extract information and create 
structured documentation in [HTML or Javadoc](#select-documentation-output-format) format.

The Dokka Gradle plugin v2 mode is enabled by default and aligns with Gradle best practices:

* Adopts Gradle types, which leads to better performance.
* Uses an intuitive top-level DSL configuration instead of a low-level task-based setup, which simplifies the build scripts and their readability.
* Takes a more declarative approach to documentation aggregation, which makes multi-project documentation easier to manage.
* Uses a type-safe plugin configuration, which improves the reliability and maintainability of your build scripts.
* Fully supports Gradle [configuration cache](https://docs.gradle.org/current/userguide/configuration_cache.html) and 
  [build cache](https://docs.gradle.org/current/userguide/build_cache.html), which improves performance and simplifies build work.

Read this guide for further information on changes and migration from DGP v1 to v2 modes.

## Before you start

Before starting the migration, complete the following steps.

### Verify supported versions

Ensure that your project meets the minimum version requirements:

| **Tool**                                                                          | **Version**   |
|-----------------------------------------------------------------------------------|---------------|
| [Gradle](https://docs.gradle.org/current/userguide/upgrading_version_8.html)      | 7.6 or higher |
| [Android Gradle plugin](https://developer.android.com/build/agp-upgrade-assistant) | 7.0 or higher |
| [Kotlin Gradle plugin](https://kotlinlang.org/docs/gradle-configure-project.html) | 1.9 or higher |

### Enable DGP v2

Update the Dokka version to %dokkaVersion% in the `plugins {}` block of your project’s `build.gradle.kts` file:

```kotlin
plugins {
    kotlin("jvm") version "2.1.10"
    id("org.jetbrains.dokka") version "%dokkaVersion%"
}
```

Alternatively,
you can use [version catalog](https://docs.gradle.org/current/userguide/platforms.html#sub:version-catalog)
to enable the Dokka Gradle plugin v2.

> By default, DGP v2 generates documentation in HTML format. To generate Javadoc or both HTML and Javadoc formats,
> add the appropriate plugins. For more information about the plugins, see [Select documentation output format](#select-documentation-output-format).
>
{style="tip"}

### Enable migration helpers

In the project's `gradle.properties` file, set the following Gradle property to activate DGP v2 with helpers:

```text
org.jetbrains.dokka.experimental.gradle.pluginMode=V2EnabledWithHelpers
```

> If your project doesn't have a `gradle.properties` file, create one in the root directory of your project.
>
{style="tip"}

This property activates the DGP v2 plugin with migration helpers. These helpers prevent compilation errors when build scripts reference
tasks from DGP v1 that are no longer available in DGP v2.

> Migration helpers do not actively assist with the migration. They only keep your build script from breaking while you 
> transition to the new API.
>
{style="note"}

After completing the migration, [remove the migration helpers flag](#remove-the-migration-helpers-flag).

### Sync your project with Gradle

After enabling DGP v2 and migration helpers, 
sync your project with Gradle to ensure DGP v2 is properly applied:

* If you use IntelliJ IDEA, click the **Reload All Gradle Projects** ![Reload button](gradle-reload-button.png){width=30}{type="joined"} button in the Gradle tool window.
* If you use Android Studio, select **File** | **Sync Project with Gradle Files**.

## Migrate your project

After updating the Dokka Gradle plugin to v2, follow the migration steps applicable to your project.

### Adjust configuration options

DGP v2 introduces some changes in the [Gradle configuration options](dokka-gradle-configuration-options.md). In the `build.gradle.kts` file, adjust the configuration 
options according to your project setup.

#### Top-level DSL configuration in DGP v2

Replace the configuration syntax of DGP v1 with the top-level `dokka {}` DSL configuration of DGP v2:

Configuration in DGP v1:

```kotlin
tasks.withType<DokkaTask>().configureEach {
    suppressInheritedMembers.set(true)
    failOnWarning.set(true)
    dokkaSourceSets {
        named("main") {
            moduleName.set("Project Name")
            includes.from("README.md")
            sourceLink {
                localDirectory.set(file("src/main/kotlin"))
                remoteUrl.set(URL("https://example.com/src"))
                remoteLineSuffix.set("#L")
            }
        }
    }
}

tasks.dokkaHtml {
    pluginConfiguration<DokkaBase, DokkaBaseConfiguration> {
        customStyleSheets.set(listOf("styles.css"))
        customAssets.set(listOf("logo.png"))
        footerMessage.set("(c) Your Company")
    }
}
```

Configuration in DGP v2:

The syntax of `build.gradle.kts` files differs from regular `.kt` files (such as those used for custom Gradle plugins) because Gradle's Kotlin DSL uses type-safe accessors.

<tabs group="dokka-configuration">
<tab title="Gradle Kotlin DSL" group-key="kotlin">

```kotlin
// build.gradle.kts

dokka {
    moduleName.set("Project Name")
    dokkaPublications.html {
        suppressInheritedMembers.set(true)
        failOnWarning.set(true)
    }
    dokkaSourceSets.main {
        includes.from("README.md")
        sourceLink {
            localDirectory.set(file("src/main/kotlin"))
            remoteUrl("https://example.com/src")
            remoteLineSuffix.set("#L")
        }
    }
    pluginsConfiguration.html {
        customStyleSheets.from("styles.css")
        customAssets.from("logo.png")
        footerMessage.set("(c) Your Company")
    }
}
```

</tab>
<tab title="Kotlin custom plugin" group-key="kotlin custom">

```kotlin
// CustomPlugin.kt

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.jetbrains.dokka.gradle.DokkaExtension
import org.jetbrains.dokka.gradle.engine.plugins.DokkaHtmlPluginParameters

abstract class CustomPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        project.plugins.apply("org.jetbrains.dokka")

        project.extensions.configure(DokkaExtension::class.java) { dokka ->

            dokka.dokkaPublications.named("html") { publication ->
                publication.suppressInheritedMembers.set(true)
                publication.failOnWarning.set(true)
            }

            dokka.dokkaSourceSets.named("main") { dss ->
                dss.includes.from("README.md")
                dss.sourceLink {
                    it.localDirectory.set(project.file("src/main/kotlin"))
                    it.remoteUrl("https://example.com/src")
                    it.remoteLineSuffix.set("#L")
                }
            }

            dokka.pluginsConfiguration.named("html", DokkaHtmlPluginParameters::class.java) { html ->
                html.customStyleSheets.from("styles.css")
                html.customAssets.from("logo.png")
                html.footerMessage.set("(c) Your Company")
            }
        }
    }
}
```

</tab>
</tabs>

#### Visibility settings

Set the `documentedVisibilities` property from `Visibility.PUBLIC` to `VisibilityModifier.Public`.

Configuration in DGP v1:

```kotlin
import org.jetbrains.dokka.DokkaConfiguration.Visibility

// ...
documentedVisibilities.set(
    setOf(Visibility.PUBLIC)
) 
```

Configuration in DGP v2:

```kotlin
import org.jetbrains.dokka.gradle.engine.parameters.VisibilityModifier

// ...
documentedVisibilities.set(
    setOf(VisibilityModifier.Public)
)

// OR

documentedVisibilities(VisibilityModifier.Public)
```

Additionally, use DGP v2's [utility function](https://github.com/Kotlin/dokka/blob/v2.3.1/dokka-runners/dokka-gradle-plugin/src/main/kotlin/engine/parameters/HasConfigurableVisibilityModifiers.kt#L14-L16) to add documented visibilities:

```kotlin
fun documentedVisibilities(vararg visibilities: VisibilityModifier): Unit =
    documentedVisibilities.set(visibilities.asList()) 
```

#### Source links

Configure source links to allow navigation from the generated documentation to the corresponding source code in a remote repository. 
Use the `dokkaSourceSets.main{}` block for this configuration.

Configuration in DGP v1:

```kotlin
tasks.withType<DokkaTask>().configureEach {
    dokkaSourceSets {
        named("main") {
            sourceLink {
                localDirectory.set(file("src/main/kotlin"))
                remoteUrl.set(URL("https://github.com/your-repo"))
                remoteLineSuffix.set("#L")
            }
        }
    }
}
```

Configuration in DGP v2:

The syntax of `build.gradle.kts` files differs from regular `.kt` files (such as those used for custom Gradle plugins) because Gradle's Kotlin DSL uses type-safe accessors.

<tabs group="dokka-configuration">
<tab title="Gradle Kotlin DSL" group-key="kotlin">

```kotlin
// build.gradle.kts

dokka {
    dokkaSourceSets.main {
        sourceLink {
            localDirectory.set(file("src/main/kotlin"))
            remoteUrl("https://github.com/your-repo")
            remoteLineSuffix.set("#L")
        }
    }
}
```

</tab>
<tab title="Kotlin custom plugin" group-key="kotlin custom">

```kotlin
// CustomPlugin.kt

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.jetbrains.dokka.gradle.DokkaExtension

abstract class CustomPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        project.plugins.apply("org.jetbrains.dokka")
        project.extensions.configure(DokkaExtension::class.java) { dokka ->
            dokka.dokkaSourceSets.named("main") { dss ->
                dss.includes.from("README.md")
                dss.sourceLink {
                    it.localDirectory.set(project.file("src/main/kotlin"))
                    it.remoteUrl("https://example.com/src")
                    it.remoteLineSuffix.set("#L")
                }
            }
        }
    }
}
```

</tab>
</tabs>

Since the source link configuration has [changed](https://docs.gradle.org/current/userguide/upgrading_version_8.html#deprecated_invalid_url_decoding),
use the `URI` class instead of `URL` to specify the remote URL.

Configuration in DGP v1:

```kotlin
remoteUrl.set(URL("https://github.com/your-repo"))
```

Configuration in DGP v2:

```kotlin
remoteUrl.set(URI("https://github.com/your-repo"))

// or

remoteUrl("https://github.com/your-repo")
```

Additionally, DGP v2 has two [utility functions](https://github.com/Kotlin/dokka/blob/220922378e6c68eb148fda2ec80528a1b81478c9/dokka-runners/dokka-gradle-plugin/src/main/kotlin/engine/parameters/DokkaSourceLinkSpec.kt#L82-L96)
for setting the URL:

```kotlin
fun remoteUrl(@Language("http-url-reference") value: String): Unit =
    remoteUrl.set(URI(value))

// and

fun remoteUrl(value: Provider<String>): Unit =
    remoteUrl.set(value.map(::URI))
```

#### External documentation links

Register external documentation links using the `register()` method to define each link.
The `externalDocumentationLinks` API uses this method aligning with Gradle DSL conventions.

Configuration in DGP v1:

```kotlin
tasks.dokkaHtml {
    dokkaSourceSets {
        configureEach {
            externalDocumentationLink {
                url = URL("https://example.com/docs/")
                packageListUrl = File("/path/to/package-list").toURI().toURL()
            }
        }
    }
}
```

Configuration in DGP v2:

```kotlin
dokka {
    dokkaSourceSets.configureEach {
        externalDocumentationLinks.register("example-docs") {
            url("https://example.com/docs/")
            packageListUrl("https://example.com/docs/package-list")
        }
    }
}
```

#### Custom assets

Use the [`customAssets`](dokka-html.md#customize-assets) property with collections of 
files [(`FileCollection`)](https://docs.gradle.org/8.10/userguide/lazy_configuration.html#working_with_files_in_lazy_properties) instead of lists (`var List<File>`).

Configuration in DGP v1:

```kotlin
customAssets = listOf(file("example.png"), file("example2.png"))
```

Configuration in DGP v2:

```kotlin
customAssets.from("example.png", "example2.png")
```

#### Output directory

Use the `dokka {}` block to specify the output directory for the generated Dokka documentation.

Configuration in DGP v1:

```kotlin
tasks.dokkaHtml {
    outputDirectory.set(layout.buildDirectory.dir("dokkaDir"))
}
```

Configuration in DGP v2:

```kotlin
dokka {
    dokkaPublications.html {
        outputDirectory.set(layout.buildDirectory.dir("dokkaDir"))
    }
}
```

#### Output directory for additional files

Specify the output directory and include additional files for both single-module and multi-module projects inside the `dokka {}`
block.

In DGP v2, the configuration for single-module and multi-module projects is unified. 
Instead of configuring `dokkaHtml` and `dokkaHtmlMultiModule` tasks separately, specify the settings in `dokkaPublications.html {}`
within the `dokka {}` block.

For multi-module projects, set the output directory and include additional files (such as `README.md`) in the configuration of the root project.

Configuration in DGP v1:

```kotlin
tasks.dokkaHtmlMultiModule {
    outputDirectory.set(rootDir.resolve("docs/api/0.x"))
    includes.from(project.layout.projectDirectory.file("README.md"))
}
```

Configuration in DGP v2:

The syntax of `build.gradle.kts` files differs from regular `.kt` files (such as those used for custom Gradle plugins) because Gradle's Kotlin DSL uses type-safe accessors.

<tabs group="dokka-configuration">
<tab title="Gradle Kotlin DSL" group-key="kotlin">

```kotlin
// build.gradle.kts

dokka {
    dokkaPublications.html {
        outputDirectory.set(rootDir.resolve("docs/api/0.x"))
        includes.from(project.layout.projectDirectory.file("README.md"))
    }
}
```

</tab>
<tab title="Kotlin custom plugin" group-key="kotlin custom">

```kotlin
// CustomPlugin.kt

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.jetbrains.dokka.gradle.DokkaExtension

abstract class CustomPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        project.plugins.apply("org.jetbrains.dokka")
        project.extensions.configure(DokkaExtension::class.java) { dokka ->
            dokka.dokkaPublications.named("html") { html ->
                html.outputDirectory.set(project.rootDir.resolve("docs/api/0.x"))
                html.includes.from(project.layout.projectDirectory.file("README.md"))
            }
        }
    }
}
```

</tab>
</tabs>

### Configure Dokka plugins

Configuring built-in Dokka plugins with JSON is deprecated in favor of a type-safe DSL. This change improves compatibility 
with Gradle's incremental build system and improves task input tracking.

Configuration in DGP v1:

In DGP v1, Dokka plugins were configured manually using JSON. This approach caused issues with [registering task inputs](https://docs.gradle.org/current/userguide/incremental_build.html) 
for Gradle up-to-date checks.

Here is an example of the deprecated JSON-based configuration for the [Dokka Versioning plugin](https://kotl.in/dokka-versioning-plugin):

```kotlin
tasks.dokkaHtmlMultiModule {
    pluginsMapConfiguration.set(
        mapOf(
            "org.jetbrains.dokka.versioning.VersioningPlugin" to """
                { "version": "1.2", "olderVersionsDir": "$projectDir/dokka-docs" }
                """.trimIndent()
        )
    )
}
```

Configuration in DGP v2:

In DGP v2, Dokka plugins are configured using type-safe DSL. To configure Dokka plugins in a type-safe way, use the `pluginsConfiguration{}` block:

```kotlin
dokka {
    pluginsConfiguration {
        versioning {
            version.set("1.2")
            olderVersionsDir.set(projectDir.resolve("dokka-docs"))
        }
    }
}
```

For an example of the DGP v2 configuration, see the
[Dokka's versioning plugin](https://github.com/Kotlin/dokka/tree/master/examples/gradle-v2/versioning-multimodule-example).

DGP v2 allows you to extend its functionality by [configuring custom plugins](https://github.com/Kotlin/dokka/blob/ae3840edb4e4afd7b3e3768a5fddfe8ec0e08f31/examples/gradle-v2/custom-dokka-plugin-example/demo-library/build.gradle.kts).
Custom plugins enable additional processing or modifications to the documentation generation process.

### Share Dokka configuration across subprojects

DPG v2 moves away from using `subprojects {}` or `allprojects {}` to share configuration across subprojects. In future Gradle versions, 
using these approaches will [lead to errors](https://docs.gradle.org/current/userguide/isolated_projects.html).

Follow the steps below to properly share Dokka configuration in multi-module projects [with existing convention plugins](#multi-module-projects-with-convention-plugins)
or [without convention plugins](#multi-module-projects-without-convention-plugins).

After sharing the Dokka configuration, you can aggregate the documentation from multiple subprojects into a single output. For more information, see
[Update documentation aggregation in multi-module projects](#update-documentation-aggregation-in-multi-module-projects).

> For a multi-module project example, see the [Dokka GitHub repository](https://github.com/Kotlin/dokka/tree/master/examples/gradle-v2/multimodule-example).
>
{style="tip"}

#### Multi-module projects without convention plugins

If your project doesn't use convention plugins, you can still share Dokka configurations by directly configuring each subproject. 
This involves manually setting up the shared configuration in each subproject's `build.gradle.kts` file. While this approach is less centralized, 
it avoids the need for additional setups like convention plugins.

Otherwise, if your project uses convention plugins, you can also share the Dokka configuration in multi-module projects 
by creating a convention plugin in the `buildSrc` directory, and then applying the plugin to your subprojects.

##### Set up the buildSrc directory

1. In your project root, create a `buildSrc` directory containing two files:

   * `settings.gradle.kts`
   * `build.gradle.kts`

2. In the `buildSrc/settings.gradle.kts` file, add the following snippet:

   ```kotlin
   rootProject.name = "buildSrc"
   ```

3. In the `buildSrc/build.gradle.kts` file, add the following snippet:

    ```kotlin
    plugins {
        `kotlin-dsl`
    }
    
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
    
    dependencies {
        implementation("org.jetbrains.dokka:dokka-gradle-plugin:%dokkaVersion%")
    }   
    ```

##### Set up the Dokka convention plugin

After setting up the `buildSrc` directory:

1. Create a `buildSrc/src/main/kotlin/dokka-convention.gradle.kts` file to host the [convention plugin](https://docs.gradle.org/current/userguide/custom_plugins.html#sec:convention_plugins).
2. In the `dokka-convention.gradle.kts` file, add the following snippet:

    ```kotlin
    plugins {
        id("org.jetbrains.dokka") 
    }

    dokka {
        // The shared configuration goes here
    }
    ```

   You need to add the shared Dokka [configuration](#adjust-configuration-options) common to all subprojects within the `dokka {}` block.
   Also, you don't need to specify a Dokka version. The version is already set in the `buildSrc/build.gradle.kts` file.

##### Apply the convention plugin to your subprojects

Apply the Dokka convention plugin across your subprojects by adding it to each subproject's `build.gradle.kts` file:

```kotlin
plugins {
    id("dokka-convention")
}
```

#### Multi-module projects with convention plugins

If you already have convention plugins, create a dedicated Dokka convention plugin following [Gradle's documentation](https://docs.gradle.org/current/userguide/custom_plugins.html#sec:convention_plugins).

Then, follow the steps to [set up the Dokka convention plugin](#set-up-the-dokka-convention-plugin) and 
[apply it across your subprojects](#apply-the-convention-plugin-to-your-subprojects).

### Update documentation aggregation in multi-module projects

Dokka can aggregate the documentation from multiple subprojects into a single output or publication.

As [explained](#apply-the-convention-plugin-to-your-subprojects), apply the Dokka plugin to all documentable subprojects before aggregating the documentation.

Aggregation in DGP v2 uses the `dependencies {}` block instead of tasks and can be added in any `build.gradle.kts` file. 

In DGP v1, aggregation was implicitly created in the root project. To replicate this behavior in DGP v2, add the `dependencies {}` block 
in the `build.gradle.kts` file of the root project.

Aggregation in DGP v1:

```kotlin
    tasks.dokkaHtmlMultiModule {
        // ...
    }
```

Aggregation in DGP v2:

```kotlin
dependencies {
    dokka(project(":some-subproject:"))
    dokka(project(":another-subproject:"))
}
```

### Change directory of aggregated documentation

When DGP aggregates subprojects, each subproject has its own subdirectory within the aggregated documentation.

In DGP v2, the aggregation mechanism has been updated to better align with Gradle conventions. 
DGP v2 now preserves the full subproject directory to prevent conflicts when aggregating 
documentation in any location.

Aggregation directory in DGP v1:

In DGP v1, aggregated documentation was placed in a collapsed directory structure. 
For example, given a project with an aggregation in `:turbo-lib` and a nested subproject `:turbo-lib:maths`, 
the generated documentation was placed under:

```text
turbo-lib/build/dokka/html/maths/
```

Aggregation directory in DGP v2:

DGP v2 ensures each subproject has a unique directory by retaining the full project structure. The same aggregated documentation 
now follows this structure:

```text
turbo-lib/build/dokka/html/turbo-lib/maths/
```

This change prevents subprojects with the same name from clashing. However, since the directory structure has changed, external links 
may become outdated, potentially causing `404` errors.

#### Revert to the DGP v1 directory behavior

If your project depends on the directory structure used in DGP v1, you can revert this behavior by manually specifying the subproject directory.
Add the following configuration to the `build.gradle.kts` file of each subproject:

```kotlin
// /turbo-lib/maths/build.gradle.kts

plugins {
    id("org.jetbrains.dokka")
}

dokka {
    // Overrides the subproject directory to match the V1 structure
    modulePath.set("maths")
}
```

### Generate documentation with the updated task

DGP v2 has renamed the Gradle tasks that generate the API documentation.

Task in DGP v1:

```text
./gradlew dokkaHtml

// or

./gradlew dokkaHtmlMultiModule
```

Task in DGP v2:

```text
./gradlew :dokkaGenerate
```

The `dokkaGenerate` task generates the API documentation in the `build/dokka/` directory.

In the DGP v2 version, the `dokkaGenerate` task name works for both single and multi-module projects. You can use different tasks
to generate output in HTML, Javadoc or both HTML and Javadoc. For more information, see [Select documentation output format](#select-documentation-output-format).

### Select documentation output format

> The Javadoc output format is in [Alpha](https://kotlinlang.org/docs/components-stability.html#stability-levels-explained).
> You may find bugs and experience migration issues when using it. Successful integration with tools that accept Javadoc
> as input is not guaranteed. Use it at your own risk.
>
{style="warning"}

The default output format for DGP v2 is HTML. However, you can choose to generate the API documentation in HTML, Javadoc, 
or both formats at the same time:

1. Place the corresponding plugin `id` in the `plugins {}` block of your project's `build.gradle.kts` file:

   ```kotlin
   plugins {
       // Generates HTML documentation
       id("org.jetbrains.dokka") version "%dokkaVersion%"

       // Generates Javadoc documentation
       id("org.jetbrains.dokka-javadoc") version "%dokkaVersion%"

       // Keeping both plugin IDs generates both formats
   }
   ```

2. Run the corresponding Gradle task.

Here is a list of the plugin `id` and Gradle task that correspond to each format:

|             | **HTML**                       | **Javadoc**                         | **Both**                          |
|-------------|--------------------------------|-------------------------------------|-----------------------------------|
| Plugin `id` | `id("org.jetbrains.dokka")`    | `id("org.jetbrains.dokka-javadoc")` | Use both HTML and Javadoc plugins |
| Gradle task | `./gradlew :dokkaGeneratePublicationHtml` | `./gradlew :dokkaGeneratePublicationJavadoc`   | `./gradlew :dokkaGenerate`        |

> The `dokkaGenerate` task generates documentation in all available formats based on the applied plugins. 
> If both the HTML and Javadoc plugins are applied, you can choose to generate only HTML by running the `dokkaGeneratePublicationHtml` task, 
> or only Javadoc by running the `dokkaGeneratePublicationJavadoc` task.
> 
{style="tip"}

If you're using IntelliJ IDEA, you may see the `dokkaGenerateHtml` Gradle task.
This task is simply an alias of `dokkaGeneratePublicationHtml`. Both tasks perform exactly the same operation.

### Address deprecations and removals

* **Output format support:** DGP v2 only supports HTML and Javadoc output. Experimental formats like Markdown and Jekyll are no longer supported.
* **Collector task:** `DokkaCollectorTask` has been removed. Now, you need to generate the documentation separately for
  each subproject and then [aggregate the documentation](#update-documentation-aggregation-in-multi-module-projects) if necessary.

## Finalize your migration

After you've migrated your project, perform these steps to wrap up and improve performance.

### Remove the migration helpers flag

After successful migration, remove the following flag from the project's `gradle.properties` file:

```text
org.jetbrains.dokka.experimental.gradle.pluginMode=V2EnabledWithHelpers
```

DGP v2 is enabled by default, so no flag is required.

If you removed references to Gradle tasks from DGP v1 that are no longer available in DGP v2, 
you shouldn't see compilation errors related to it.

### Enable build cache and configuration cache

DGP v2 now supports Gradle build cache and configuration cache, improving build performance.

* To enable build cache, follow instructions in the [Gradle build cache documentation](https://docs.gradle.org/current/userguide/build_cache.html#sec:build_cache_enable).
* To enable configuration cache, follow instructions in the [Gradle configuration cache documentation](https://docs.gradle.org/current/userguide/configuration_cache.html#config_cache:usage:enable ).

## What's next

* [Explore more DGP v2 project examples](https://github.com/Kotlin/dokka/tree/master/examples/gradle-v2). 
* [Get started with Dokka](dokka-get-started.md).
* [Learn more about Dokka plugins](dokka-plugins.md).