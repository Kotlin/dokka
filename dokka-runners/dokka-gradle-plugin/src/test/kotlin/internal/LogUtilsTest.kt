/*
 * Copyright 2014-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.dokka.gradle.internal

import org.gradle.api.logging.Logger
import org.gradle.api.logging.Logging
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

class LogUtilsTest {

    @Test
    fun `lazy warn logs at warn level`() {
        val logger = RecordingLogger()
        logger.warn { "message" }
        assertEquals(listOf("warn: message"), logger.messages)
    }

    @Test
    fun `lazy info logs at info level`() {
        val logger = RecordingLogger()
        logger.info { "message" }
        assertEquals(listOf("info: message"), logger.messages)
    }

    @Test
    fun `lazy debug logs at debug level`() {
        val logger = RecordingLogger()
        logger.debug { "message" }
        assertEquals(listOf("debug: message"), logger.messages)
    }

    @Test
    fun `lazy message is not evaluated when level is disabled`() {
        val logger = RecordingLogger(enabled = false)
        logger.warn { fail("`warn {}` should not be evaluated") }
        logger.info { fail("`info {}` should not be evaluated") }
        logger.debug { fail("`debug {}` should not be evaluated") }
        assertEquals(emptyList(), logger.messages)
    }

    /** Records the messages passed to the single-argument `warn`/`info`/`debug` methods. */
    private class RecordingLogger(
        private val enabled: Boolean = true,
    ) : Logger by Logging.getLogger(RecordingLogger::class.java) {
        val messages = mutableListOf<String>()

        override fun isWarnEnabled(): Boolean = enabled
        override fun isInfoEnabled(): Boolean = enabled
        override fun isDebugEnabled(): Boolean = enabled

        override fun warn(msg: String) {
            messages += "warn: $msg"
        }

        override fun info(msg: String) {
            messages += "info: $msg"
        }

        override fun debug(msg: String) {
            messages += "debug: $msg"
        }
    }
}
