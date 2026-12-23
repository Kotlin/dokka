/*
 * Copyright 2014-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.kotlin.documentation.pages

/**
 * Turn a declaration name into a URL path segment, ported from v1's
 * `DokkaLocationProvider.identifierToFilename` (P-05, P-06 of the page anatomy):
 *
 *  - camel case becomes dashes and lowercase: `SimpleKotlinClass` -> `-simple-kotlin-class`
 *    (the leading dash is real — every class segment in a v1 URL starts with one);
 *  - reserved file names are wrapped in dashes: `out` -> `--out--`;
 *  - reserved characters become their char codes: `%` -> `[37]`.
 *
 * Package names are NOT passed through here: v1 keeps them as-is (`pathName`
 * of a `PackagePageNode` is the raw name).
 */
private val reservedFilenames: Set<String> = setOf(
    "index", "con", "aux", "lst", "prn", "nul", "eof", "inp", "out", "all-types"
)

// Taken from: https://stackoverflow.com/questions/1976007/what-characters-are-forbidden-in-windows-and-linux-directory-names
private val reservedCharacters: Set<Char> = setOf('|', '>', '<', '*', ':', '"', '?', '%')

fun identifierToFilename(name: String): String {
    if (name.isEmpty()) return "--root--"
    val lowercase = name.replace("[A-Z]".toRegex()) { matchResult -> "-" + matchResult.value.lowercase() }
    val withoutReservedFilenames = if (lowercase in reservedFilenames) "--$lowercase--" else lowercase
    return reservedCharacters.fold(withoutReservedFilenames) { acc, character ->
        if (character in acc) acc.replace(character.toString(), "[${character.code}]")
        else acc
    }
}
