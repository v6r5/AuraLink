package dev.auralink.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EnvironmentUnpackTest {
    @Test fun `rejects blank`() { assertNull(EnvironmentUnpack.sanitizeEntry("")); assertNull(EnvironmentUnpack.sanitizeEntry("   ")) }
    @Test fun `rejects absolute and home`() { assertNull(EnvironmentUnpack.sanitizeEntry("/etc/passwd")); assertNull(EnvironmentUnpack.sanitizeEntry("~/x")) }
    @Test fun `rejects drive and backslash`() { assertNull(EnvironmentUnpack.sanitizeEntry("C:/x")); assertNull(EnvironmentUnpack.sanitizeEntry("a" + 92.toChar() + "b")) }
    @Test fun `rejects traversal`() { assertNull(EnvironmentUnpack.sanitizeEntry("../x")); assertNull(EnvironmentUnpack.sanitizeEntry("a/../b")); assertNull(EnvironmentUnpack.sanitizeEntry("./a")) }
    @Test fun `accepts safe`() { assertEquals("a/b.txt", EnvironmentUnpack.sanitizeEntry("a/b.txt")); assertEquals("a/b", EnvironmentUnpack.sanitizeEntry("a//b/")) }
}
