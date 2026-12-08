package com.mwilky.hilight.plus.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GeminiWatcherTest {

    private val pkg = GeminiWatcher.GEMINI_PACKAGE

    @Test
    fun parsesSinglePrimaryUserUid() {
        assertEquals(10234, GeminiWatcher.parseUid("package:$pkg uid:10234\n"))
    }

    @Test
    fun parsesPrimaryUidWhenWorkProfileOrPrivateSpacePresent() {
        assertEquals(10234, GeminiWatcher.parseUid("package:$pkg uid:10234,1010234\n"))
        assertEquals(10234, GeminiWatcher.parseUid("package:$pkg uid:1010234,10234\n"))
    }

    @Test
    fun fallsBackToSecondaryUidIfPrimaryAbsent() {
        assertEquals(1010234, GeminiWatcher.parseUid("package:$pkg uid:1010234\n"))
    }

    @Test
    fun ignoresPrefixCollisionsAndMissingPackage() {
        assertNull(GeminiWatcher.parseUid("package:$pkg.extra uid:10234\n"))
        assertNull(GeminiWatcher.parseUid(""))
    }
}
