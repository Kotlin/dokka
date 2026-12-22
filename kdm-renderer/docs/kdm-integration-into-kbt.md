KDM integration into KBT
OSIP: https://youtrack.jetbrains.com/issue/OSIP-1303/KDM-analyzer-integration-in-build-tools
Main idea

First, implemented in BTA, then in KGP. Then in Maven, Bazel, etc.
Kotlin Toolchain folks could be involved after the BTA design is done.
The document focuses on BTA and KGP for now.

Related docs/issues for reference:
BTA for Kotlin/Native
RFC – Build Tools API Design (external)
TypeScript export BTA: https://youtrack.jetbrains.com/issue/KT-87086
TypeScript export KGP: https://youtrack.jetbrains.com/issue/KT-87087
Standalone usage

For model generation, BTA most likely needed; standalone in future.
For HTML generation, no BTA needed, just some standalone component with minimal API.

What should non-KGP users do, like Google? See comments - https://github.com/Kotlin/KEEP/discussions/484#discussioncomment-16892289

The analyzer can be a standalone tool and called directly without KGP. Though KGP integration is a VERY convenience wrapper that automatically provides sources, classpaths, and configuration, especially for KMP.

Is there any “policy” on how all those tools should be provided?
E.g., ABI validation could be used without BTA.
Operations
The default workflow for the user of the KGP should be something like:
If users want to generate an HTML API reference, they run a task like generateHtml
If users want to generate just a model file, they run generateDocumentationModel

generateHtml should depend on generateDocumentationModel and use it’s results to generate, well, HTML website.

So, overall, the pipeline for HTML generation is:
Generate model based on sources
Generate HTML pages based on the model(s)
Bundle HTML pages + some js/css/etc into s a bundle
Model generation

Output: generated file with the model.

Top-level inputs:
Filters:
See XXX
Visibility & filters like in ABI validation (annotations & patterns)
Source links
See XXX
Logal directory, base remote URL, remoteLineSuffix
Multiple entries
Diagnostics related ones (not yet designed):
allWarningsAsErrors (Dokka name: failOnWarning)
reportUndocumented or other way to control which diagnostics will be reported
E.g., we might want to report kotlin FE diagnostic from compiler, as in IDE; currently Dokka doesn’t do this.

Source-set-based inputs (see KdAnalyzerSourceSet):
id as in commonMain
dependsOn relationships
Kotlin apiVersion/languageVersion for analysis
TBD: Should we provide move configuration here?
Main Classpath & Sources
Samples classpath and sources
Module-docs/package-docs (as in Dokka for starters)
Source-set level, because link resolution could be different, and there could be packages only in jvmMain

Open questions and where to put them:
How to ensure, that enabled in compiler language features are supported?
See XXX
Should source-set configuration accept additional compiler arguments in some way which will be then passed to AA?
Re-use languageSettings like solution from KGP?
Compiler plugins - later on - see XXX

For reference:
Current Dokka config: https://github.com/JetBrains/kotlin/blob/f945474229200b87915781fd9b4c235492d59bd9/libraries/tools/kotlin-documentation-model/analyzer/src/main/kotlin/org/jetbrains/dokka/configuration.kt#L103
Related filters research: https://docs.google.com/document/d/1nY8aFvekxLtj8PFXKLt_vfBiErKugZ2vyUToUvWuADA/edit?tab=t.0#heading=h.oxgwlxgk6oqm
HTML generation

Inputs:
Multiple KDM artifacts (aggregated variant)
Templates configuration
Styles and other resource overrides
External links:
Multiple URLs for package lists of dependencies
In the future, it could be done automatically using klibs.io or other sources.
Some other aggregation information (?)

Output: generated folder with HTML API reference


NEW HTML RENDERING PIPELINE:
Generate pages (json) from the model, where this page json represents a full information about the page (similar to Swift Docc RenderJson)
Start react app, which will render those pages json to static HTML via NodeJS.
Instead of node, we could run it via GraalJS (40-60 MB of jars) in JVM process.
React is used to use shared UI Kotlin/JB components and Website team has more experience here
Options:
Require nodejs
Use GraalJS/QuickJS instead of Nodejs
Another approach:
Use kotlinx.html
Use template engine (mustache?)

Approaches:
Generate react app and use nodejs to convert it to HTML
Generate static HTML/js/css vis templating or kotlinx-html
Build SPA once and include it with some static generated HTML/JSON/etc

Decision: ADR-0005 (kdm-renderer/docs/decisions/ADR-0005-rendering-stack-kotlinx-html.md) — kotlinx.html in a single JVM process; no JS engine at generation time. The options above are kept as the historical record.


Complex operation (POTENTIAL FUTURE EXTENSION - out of scope, just for context sharing)
https://youtrack.jetbrains.com/issue/KT-87663 might be a nice thing, if we would like to allow users to somehow work on custom rendering, which might require "analysis" of additional markdown documents to resolve links there (like knit)
e.g. an API like: resolveKDocLinks(imports, listOf("String.trim")): Map<String, List<ID>> = mapOf("String.trim", listOf("fun:kotlin/String/trim/HASH"))
Something similar for resolving samples in external md files?
Topics - for KDoc links: [link name](docs:link/to/file.md)
Gradle Plugin or similar can provide a list of md targets, which could be resolved inside the kdoc.
KGP integration
Open questions:
How to integrate with AGP and variants?
DSL/API

Changes to existing API:
KotlinSourceSet:
New property for module/package docs?
languageSettings could be used for api/language version and enabled language features?
New top level kotlin.documentation block with “top-level options”:
moduleName - or should there be some kotlin.moduleName?
allWarningsAsErrors -
reportUndocumented
Any future interactions with explicitApi mode?
E.g., some new pre-configured library mode?
Samples
Samples serve two purposes:
They are used like tests locally - so those should be compilable/runnable
This is the main difference between just having those inlined in the docs.
TODO: see OSIP about samples
They are integrated in documentation (also, IDE is a complex topic)

Should samples be in it’s own commonSamples and co folders, and so have separate compilation, or should we for now stick with putting those in commonTest and providing a path to them (automatically?)?

Ideally, we should probably have standard paths in KGP for samples (e.g. src/commonSamples/kotlin per source-set).
Those samples then will be included in kdoc bundle. Potentially runnable in IDEA and on web with kotlin-server.
Samples could be common or e.g., jvm only.


Samples support across the spec, Gradle, IDE <- BT integration mostly -> move into BT RFC
minimal impl what currently Dokka supports
note on runnable samples
foundation for the future samples distribution
both samples in KDoc in current module, as well as for published use-cases (IDE)
for the start in build tooling, create a separate compilation:
users can add kotlin-test there
this compilation classpath can be provided to IDE for @sample resolve
this could be included in KDM
show "unused" when not used as sample
works in KGP similar to test compilation, but with different classpath
this classpath can be additionally published for IDE to make downloaded samples runnable in IDE, e.g. for kotlinx-coroutines
"sources" of it, could be also included into sources.kar in a way it will be possible to distinguish real sources and samples sources, similar to how cinterop klibs are integrated there.
expect-actual samples


Generation
There should be a task to generate the model per source-set-tree: e.g., for main or test source-sets. We can start with the main only.

The same model will then be used to generate the HTML API reference, and will be published to the Maven repository.


plugins { kotlin("jvm") } // or kmp

kotlin {
documentation {
moduleName = "kotlinx-coroutines-core"
allWarningsAsErrors = true // false by default
reportUndocumented = false // true by default
filters {
// as in ABI validation + KDM specific
// example flags:
includeDeprecated = false // true by default
includeInternal = true // false by default
exclude {
byNames.add("**.internal.**")
annotatedWith.add("foo.InternalApi")
}
}
html {
// html generation config
styles
templates
}
}


There should be a task to generate HTML for the project or aggregate across N projects. The simplest solution is needed for starters, similar to Dokka aggregation.

Design aggregation for the renderer on the KGP side.

Should we have kotlin(“aggregate”) plugin, with minimal configuration:

plugins { kotlin("aggregate") }

kotlin {
documentation {
...
}
}

dependencies {
documentation(project(":a")
documentation(project(":b")
}

Downloading
For HTML generation, we will also need to download the KDM dependencies (from MC) to retrieve additional information and set up external links.
Publication
There should be a flag that controls whether we publish the model to the Maven repository (e.g., generate an artifact and metadata), similar to publishing sources.jar.

Publication artifact: JSON file published with a dedicated classifier (e.g., kdoc similar to sources/javadoc), packaged as a jar/kar or standalone JSON artifact.

Publication is done per project. No aggregated artifact need to be published as of now.

Open questions:
Should it be opt-in or opt-out, considering that the model is “stable”?


