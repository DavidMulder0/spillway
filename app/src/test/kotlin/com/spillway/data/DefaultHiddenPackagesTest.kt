package com.spillway.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultHiddenPackagesTest {

    @Test
    fun parsesCommentsBlanksAndDuplicates() {
        val raw = """
            # source: UAD-NG
            # updatedMs: 123456789

            com.miui.analytics
              com.miui.msa.global  
            com.miui.analytics
            # trailing comment
            com.facebook.services
        """.trimIndent()

        val parsed = DefaultHiddenPackages.parse(raw)
        assertEquals(
            setOf("com.miui.analytics", "com.miui.msa.global", "com.facebook.services"),
            parsed
        )
    }

    @Test
    fun emptyInputReturnsEmptySet() {
        assertTrue(DefaultHiddenPackages.parse("   \n# only comments\n").isEmpty())
    }
}
