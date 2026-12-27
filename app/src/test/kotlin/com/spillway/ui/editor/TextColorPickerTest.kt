package com.spillway.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextColorPickerTest {

    @Test
    fun `formatHexColor strips alpha and uppercases`() {
        assertEquals("#90CAF9", formatHexColor(0xFF90CAF9.toInt()))
        assertEquals("#000000", formatHexColor(0xFF000000.toInt()))
        assertEquals("#000A1B", formatHexColor(0x80000A1B.toInt()))
    }

    @Test
    fun `parseHexColor accepts 3 and 6 digit hex with or without hash`() {
        assertEquals(0xFFFF8800.toInt(), parseHexColor("f80"))
        assertEquals(0xFFFF8800.toInt(), parseHexColor("#F80"))
        assertEquals(0xFF90CAF9.toInt(), parseHexColor("90caf9"))
        assertEquals(0xFF90CAF9.toInt(), parseHexColor("  #90CAF9  "))
    }

    @Test
    fun `parseHexColor rejects invalid lengths and characters`() {
        assertNull(parseHexColor(""))
        assertNull(parseHexColor("#"))
        assertNull(parseHexColor("12"))
        assertNull(parseHexColor("1234"))
        assertNull(parseHexColor("12345"))
        assertNull(parseHexColor("1234567"))
        assertNull(parseHexColor("ZZZZZZ"))
    }
}
