package dev.auralink.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafLimitsTest {
    @Test fun `size limit boundary`() {
        assertTrue(SafLimits.withinLimit(0))
        assertTrue(SafLimits.withinLimit(SafLimits.MAX_BYTES))
        assertFalse(SafLimits.withinLimit(SafLimits.MAX_BYTES + 1))
        assertFalse(SafLimits.withinLimit(-1))
    }

    @Test fun `safeName strips separators`() {
        assertEquals("a_b.txt", SafLimits.safeName("a/b.txt"))
        assertEquals("c_d.txt", SafLimits.safeName("c" + 92.toChar() + "d.txt"))
        assertEquals("x.txt", SafLimits.safeName("  x.txt  "))
        assertEquals("attachment.bin", SafLimits.safeName("   "))
    }
}
