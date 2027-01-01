package com.droiddeck.launcher.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalPcKeysTest {
    private val out = StringBuilder()
    private val keys = TerminalPcKeys { out.append(it) }

    private fun press(code: Int) {
        keys.key(code, true)
        keys.key(code, false)
    }

    private fun sticky(modifier: Int, code: Int): String {
        out.setLength(0)
        keys.key(modifier, true)
        press(code)
        keys.key(modifier, false)
        return out.toString()
    }

    @Test
    fun plainKeysTypeTheirLabels() {
        press(30)
        press(2)
        press(57)
        press(28)
        assertEquals("a1 \r", out.toString())
    }

    @Test
    fun shiftUppercasesLettersAndUsesShiftedGlyphs() {
        assertEquals("A", sticky(42, 30))
        assertEquals("!", sticky(54, 2))
        assertEquals("~", sticky(42, 41))
    }

    @Test
    fun capsTogglesLettersOnly() {
        press(58)
        press(30)
        press(2)
        press(58)
        press(30)
        assertEquals("A1a", out.toString())
    }

    @Test
    fun ctrlCombosBecomeControlCodes() {
        assertEquals("\u0003", sticky(29, 46))
        assertEquals("\u0004", sticky(97, 32))
        assertEquals("\u007F", sticky(29, 53))
        assertEquals("\u0000", sticky(29, 57))
    }

    @Test
    fun whileCtrlIsHeldPlainTextIsNotTyped() {
        keys.key(29, true)
        press(2)
        keys.key(29, false)
        assertTrue(out.isEmpty())
    }

    @Test
    fun altPrefixesAnEscape() {
        assertEquals("\u001B\u007F", sticky(56, 14))
        assertEquals("\u001Ba", sticky(100, 30))
    }

    @Test
    fun navigationAndFunctionKeysBecomeSequences() {
        press(103)
        press(111)
        press(102)
        press(63)
        press(59)
        press(108)
        assertEquals("\u001B[A\u001B[3~\u001B[H\u001B[15~\u001BOP\u001B[B", out.toString())
    }

    @Test
    fun tabAndShiftTab() {
        press(15)
        assertEquals("\t", out.toString())
        out.setLength(0)
        assertEquals("\u001B[Z", sticky(42, 15))
    }

    @Test
    fun clearDropsHeldModifiers() {
        keys.key(29, true)
        keys.clear()
        press(46)
        assertEquals("c", out.toString())
    }
}
