package com.safecircle

import com.safecircle.circle.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the in-repo JSON reader/writer used by QR payloads.
 *
 * This parser eats attacker-controlled input (anyone can show a user a QR code), so the
 * contract is: accept exactly the shape we emit, and return null — never throw, never
 * "recover" — for anything else.
 */
class JsonTest {

    @Test
    fun `writer emits stable, parseable output`() {
        val s = Json.Writer().putInt("v", 1).putString("t", "pair").putStringArray("d", listOf("a.com", "b.com")).build()
        assertEquals("""{"v":1,"t":"pair","d":["a.com","b.com"]}""", s)
    }

    @Test
    fun `escapes survive a round trip`() {
        val nasty = "quote\" backslash\\ newline\n tab\t unicode\u0001"
        val s = Json.Writer().putString("k", nasty).build()
        val parsed = Json.parseObject(s)
        assertNotNull(parsed)
        assertEquals(nasty, parsed!!.optString("k"))
    }

    @Test
    fun `parses the payloads we actually emit`() {
        val p = Json.parseObject("""{"v":1,"c":"circle-a","s":7,"k":"abcd"}""")!!
        assertEquals(1, p.optInt("v"))
        assertEquals("circle-a", p.optString("c"))
        assertEquals(7, p.requiredInt("s"))
        assertEquals("abcd", p.optString("k"))
    }

    @Test
    fun `missing keys fall back rather than throwing`() {
        val p = Json.parseObject("""{"a":1}""")!!
        assertEquals("fallback", p.optString("missing", "fallback"))
        assertEquals(0, p.optInt("missing"))
        assertNull("required keys must be explicit", p.requiredString("missing"))
        assertNull(p.requiredInt("missing"))
        assertTrue(p.stringList("missing").isEmpty())
    }

    @Test
    fun `a string is never silently coerced into an int`() {
        val p = Json.parseObject("""{"s":"12"}""")!!
        assertNull("quoted numbers are not numbers", p.requiredInt("s"))
        assertEquals(12, p.optInt("s", 12)) // falls back, does not parse
    }

    @Test
    fun `malformed input returns null and never throws`() {
        val bad = listOf(
            "",
            "{",
            "}",
            "[]",
            """{"a":}""",
            """{"a":1""",
            """{"a" 1}""",
            """{a:1}""",
            """{"a":"unterminated}""",
            """{"a":1}}""",
            """{"a":1} trailing""",
            """{"a":[1,2]}""",      // arrays of numbers are not part of the format
            """{"a":true}""",
            """{"a":1.5}""",
            """{"a":null}""",
            """{"a":"\q"}""",
        )
        for (b in bad) {
            assertNull("should reject: $b", Json.parseObject(b))
        }
    }

    @Test
    fun `empty object and empty array are valid`() {
        val p = Json.parseObject("""{"d":[]}""")!!
        assertTrue(p.stringList("d").isEmpty())
        assertNotNull(Json.parseObject("{}"))
    }

    @Test
    fun `negative integers are supported`() {
        val p = Json.parseObject("""{"n":-42}""")!!
        assertEquals(-42, p.requiredInt("n"))
    }

    @Test
    fun `duplicate keys keep the last value, deterministically`() {
        val p = Json.parseObject("""{"a":"first","a":"second"}""")!!
        assertEquals("second", p.optString("a"))
    }
}
