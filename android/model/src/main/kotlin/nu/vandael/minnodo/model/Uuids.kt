package nu.vandael.minnodo.model

import java.security.MessageDigest
import java.security.SecureRandom

/** UUIDs in lower case, as the server wants them. See docs/data-model.md#identifiers. */
object Uuids {
    private val random = SecureRandom()

    /** A version 7 UUID: time-ordered, for new rows. */
    fun v7(millis: Long = System.currentTimeMillis()): String {
        val bytes = ByteArray(16).also(random::nextBytes)
        var time = millis
        for (i in 5 downTo 0) {
            bytes[i] = (time and 0xff).toByte()
            time = time ushr 8
        }
        return format(bytes, version = 7)
    }

    /** A version 4 UUID: random, for the ID of a device. */
    fun v4(): String = format(ByteArray(16).also(random::nextBytes), version = 4)

    /**
     * A version 5 UUID: derived from a name, so that two devices arrive at the same ID on their
     * own.
     *
     * @param namespace the namespace, a UUID
     */
    fun v5(
        namespace: String,
        name: String,
    ): String {
        val space = namespace.replace("-", "")
        val digest = MessageDigest.getInstance("SHA-1")
        digest.update(ByteArray(16) { space.substring(it * 2, it * 2 + 2).toInt(16).toByte() })
        digest.update(name.toByteArray(Charsets.UTF_8))
        return format(digest.digest().copyOf(16), version = 5)
    }

    private fun format(
        bytes: ByteArray,
        version: Int,
    ): String {
        bytes[6] = ((bytes[6].toInt() and 0x0f) or (version shl 4)).toByte()
        bytes[8] = ((bytes[8].toInt() and 0x3f) or 0x80).toByte()
        val hex = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}"
    }
}
