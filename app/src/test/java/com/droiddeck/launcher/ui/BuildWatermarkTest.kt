package com.droiddeck.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class BuildWatermarkTest {
    @Test
    fun leaseTimeUsesWholeMinutesAndPaddedSeconds() {
        assertEquals("0:09", BuildWatermark.countdown(9))
        assertEquals("120:01", BuildWatermark.countdown(7201))
    }

}
