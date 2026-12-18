package nu.vandael.minnodo.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same cases as nextcloud/src/model/uuid.test.ts. */
class UuidsTest {
    private val format = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")

    @Test
    fun `v7 is a version 7 UUID in lower case`() {
        val uuid = Uuids.v7()
        assertTrue(uuid, format.matches(uuid))
        assertEquals('7', uuid[14])
    }

    @Test
    fun `v7 starts with the time in milliseconds`() {
        // 2026-12-14T09:30:00.123Z
        assertEquals("01a273e3-363b", Uuids.v7(1797240600123).substring(0, 13))
    }

    @Test
    fun `v7 sorts by time`() {
        assertTrue(Uuids.v7(1797240600123) < Uuids.v7(1797240600124))
    }

    @Test
    fun `v4 is a random version 4 UUID in lower case`() {
        val uuid = Uuids.v4()
        assertTrue(uuid, format.matches(uuid))
        assertEquals('4', uuid[14])
        assertNotEquals(uuid, Uuids.v4())
    }

    @Test
    fun `v5 matches the example of RFC 9562`() {
        assertEquals("2ed6657d-e927-568b-95e1-2665a8aea6a2", Uuids.v5("6ba7b810-9dad-11d1-80b4-00c04fd430c8", "www.example.com"))
    }

    @Test
    fun `v5 hashes names in UTF-8, as the web client does`() {
        val space = "79e4825a-290e-491e-b125-5d3824de561b"
        assertEquals("3891d5ab-e17f-59ef-b491-01be98104a00", Uuids.v5(space, "x".repeat(47)))
        assertEquals("a8e864b9-533c-5f39-a148-2ba5b2481f74", Uuids.v5(space, "x".repeat(48)))
        assertEquals("df76a350-8abd-50eb-bec2-0ad6d36f34f3", Uuids.v5(space, "é".repeat(40) + "/next"))
    }
}
