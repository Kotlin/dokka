/*
 * Copyright 2014-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.kotlin.documentation.pages

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.kotlin.documentation.KdBundle
import org.jetbrains.kotlin.documentation.KdElement
import org.jetbrains.kotlin.documentation.KdElementId
import org.jetbrains.kotlin.documentation.KdJson
import org.jetbrains.kotlin.documentation.KdModule
import org.jetbrains.kotlin.documentation.KdPackage
import java.io.File

private const val DEFAULT_MODEL =
    "kdm-renderer/kdm-pages/models/jvm/model.json"

private const val OUT_DIR =
    "kdm-renderer/kdm-pages/out"

fun main(args: Array<String>) {
    val file = args.firstOrNull()?.let(::File) ?: File(repoRoot(), DEFAULT_MODEL)
    println(file.absolutePath)
    if (!file.isFile) {
        println("no such file")
        return
    }

    val bundle = KdJson.decodeFromString<KdBundle>(file.readText())

    println("typed model: schema v${bundle.schemaVersion}, ${bundle.fragments.size} fragments")
    bundle.fragments.first().let { fragment ->
        val packages = fragment.elements.values.count { it is KdPackage }
        println("  ${fragment.name}: ${fragment.elements.size} elements, $packages packages")
    }

    bundle.fragments.first().let { fragment ->
        val pageSet = PageSetBuilder().buildPageSet(fragment)

        println("  page set urls:")
        pageSet.urls().forEach { println("    $it") }

        println("  presentation model:")
        val presentation = linkedMapOf<String, List<ContentNode>>()
        pageSet.modules.flatMap { it.allPages() }.forEach { page ->
            val content = buildContent(fragment, page)
            presentation[page.url] = content
        }
        writePresentation(file, presentation)
        writeSite(file, pageSet, presentation)
    }

}

private fun JsonObject.name(): String =
    (this["name"] ?: this["fragmentName"])?.jsonPrimitive?.contentOrNull ?: "?"

/**
 * Writes the presentation model to [OUT_DIR], one file per model, named after the
 * model's directory (`models/jvm/model.json` -> `presentation-jvm.json`), like the
 * existing `urls-*.txt` outputs. The shape is a map: page url -> its content nodes.
 */
private fun writePresentation(modelFile: File, presentation: Map<String, List<ContentNode>>) {
    val suffix = modelFile.parentFile?.name ?: modelFile.nameWithoutExtension
    val outFile = File(repoRoot(), "$OUT_DIR/presentation-$suffix.json")
    outFile.parentFile.mkdirs()
    outFile.writeText(PJson.encodeToString(presentation))
    println("  presentation model written to ${outFile.absolutePath}")
}

/**
 * Stage 2 (ADR-0005): renders the page set into static HTML — `out/site-<model>/`,
 * one browsable site per input model. The module page is the site root.
 */
private fun writeSite(modelFile: File, pageSet: PageSet, presentation: Map<String, List<ContentNode>>) {
    val suffix = modelFile.parentFile?.name ?: modelFile.nameWithoutExtension
    val outDir = File(repoRoot(), "$OUT_DIR/site-$suffix")
    HtmlRenderer(outDir).render(pageSet, presentation)
    println("  html site written to ${outDir.absolutePath}")
}

/**
 * Packages of a fragment. Three shapes are on disk, all read here:
 *  - branch `saveModule` output — `elements` is a list, packages are elements of kind "package";
 *  - new spec shape (`../models`) — `elements` is a map keyed by id, name in `fragmentName`;
 *  - old `Kd*` serialization (`../samples/kdp`) — packages sit in `packages` directly.
 */
private fun packagesOf(fragment: JsonObject): List<String> = when (val elements = fragment["elements"]) {
    is JsonArray -> elements.map { it.jsonObject }
    is JsonObject -> elements.values.map { it.jsonObject }
    else -> (fragment["packages"] as? JsonArray)?.map { it.jsonObject } ?: emptyList()
}
    .filter { it.stringOrNull("kind") == null || it.stringOrNull("kind") == "package" }
    .mapNotNull { it.stringOrNull("name") }

private fun JsonObject.stringOrNull(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull

private fun repoRoot(): File = generateSequence(File("").absoluteFile) { it.parentFile }
    .firstOrNull { File(it, "settings.gradle.kts").isFile }
    ?: File("").absoluteFile

/** The page and all its descendants, depth-first. */
private fun Page.allPages(): List<Page> = listOf(this) + children.flatMap { it.allPages() }
