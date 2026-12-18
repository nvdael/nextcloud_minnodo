package nu.vandael.minnodo.model

/**
 * Position keys: strings that sort in the intended order by plain comparison, so an item can be
 * placed between two others without changing any other item. See docs/data-model.md#positions.
 *
 * This is the algorithm of David Greenspan's "Implementing Fractional Indexing", with the digits
 * 0-9, A-Z and a-z. A key is an integer part followed by a fraction:
 *
 * - the integer part's first character gives its length: `a` to `z` for 2 to 27 characters,
 *   `A` to `Z` for 27 down to 2, for integers below zero; `a0` is zero;
 * - the fraction never ends in `0`, so there is always room before a key.
 *
 * It follows nextcloud/src/model/positions.ts step by step; both pass the cases in
 * testdata/positions.json.
 */
object Positions {
    private const val DIGITS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    private const val ZERO = "a0"
    private val smallestInteger = "A" + "0".repeat(26)

    /** Orders items by position, and items with the same position by ID. */
    val order: Comparator<Positioned> = compareBy<Positioned> { it.position }.thenBy { it.id }

    /** Something with a place among others. */
    interface Positioned {
        val id: String
        val position: String
    }

    /**
     * A key between [a] and [b]. Null for [a] means the start, null for [b] the end.
     *
     * @throws IllegalArgumentException when a key is not valid, or [a] is not before [b]
     */
    fun keyBetween(
        a: String?,
        b: String?,
    ): String {
        a?.let(::validateKey)
        b?.let(::validateKey)
        require(a == null || b == null || a < b) { "$a >= $b" }
        if (a == null) {
            if (b == null) return ZERO
            val intB = integerPart(b)
            if (intB == smallestInteger) return intB + midpoint("", b.substring(intB.length))
            if (intB < b) return intB
            return requireNotNull(decrementInteger(intB)) { "cannot decrement any more" }
        }
        val intA = integerPart(a)
        val fracA = a.substring(intA.length)
        if (b == null) {
            return incrementInteger(intA) ?: (intA + midpoint(fracA, null))
        }
        val intB = integerPart(b)
        if (intA == intB) return intA + midpoint(fracA, b.substring(intB.length))
        val incremented = requireNotNull(incrementInteger(intA)) { "cannot increment any more" }
        return if (incremented < b) incremented else intA + midpoint(fracA, null)
    }

    /** A fraction between two fractions; null for [b] means the end. */
    private fun midpoint(
        a: String,
        b: String?,
    ): String {
        require(b == null || a < b) { "$a >= $b" }
        require(!a.endsWith('0') && b?.endsWith('0') != true) { "trailing zero" }
        if (b != null) {
            // The common prefix stays; the rest is a midpoint of what follows it.
            var n = 0
            while ((a.getOrNull(n) ?: '0') == b.getOrNull(n)) n++
            if (n > 0) return b.take(n) + midpoint(a.drop(n), b.drop(n))
        }
        val digitA = if (a.isEmpty()) 0 else DIGITS.indexOf(a[0])
        val digitB = if (b == null) DIGITS.length else DIGITS.indexOf(b[0])
        if (digitB - digitA > 1) {
            // As Math.round in JavaScript: halves round up.
            return DIGITS[Math.floorDiv(digitA + digitB + 1, 2)].toString()
        }
        // The first digits are next to each other.
        if (b != null && b.length > 1) return b.substring(0, 1)
        return DIGITS[digitA].toString() + midpoint(a.drop(1), null)
    }

    /** The length of an integer part, from its first character. */
    private fun integerLength(head: Char): Int = when (head) {
        in 'a'..'z' -> head - 'a' + 2
        in 'A'..'Z' -> 'Z' - head + 2
        else -> throw IllegalArgumentException("invalid order key head: $head")
    }

    private fun integerPart(key: String): String {
        val length = integerLength(key.first())
        require(length <= key.length) { "invalid order key: $key" }
        return key.substring(0, length)
    }

    /** Throws when a key is not one this algorithm makes. */
    private fun validateKey(key: String) {
        require(key != smallestInteger && key.isNotEmpty() && key.all { it in DIGITS }) { "invalid order key: $key" }
        require(!key.substring(integerPart(key).length).endsWith('0')) { "invalid order key: $key" }
    }

    /** The next integer, or null after the largest. */
    private fun incrementInteger(integer: String): String? {
        val head = integer[0]
        val digits = integer.drop(1).toMutableList()
        var carry = true
        var i = digits.size - 1
        while (carry && i >= 0) {
            val digit = DIGITS.indexOf(digits[i]) + 1
            if (digit == DIGITS.length) {
                digits[i] = '0'
            } else {
                digits[i] = DIGITS[digit]
                carry = false
            }
            i--
        }
        if (!carry) return head.toString() + digits.joinToString("")
        if (head == 'Z') return ZERO
        if (head == 'z') return null
        val nextHead = head + 1
        if (nextHead > 'a') digits.add('0') else digits.removeAt(digits.size - 1)
        return nextHead.toString() + digits.joinToString("")
    }

    /** The integer before, or null before the smallest. */
    private fun decrementInteger(integer: String): String? {
        val head = integer[0]
        val digits = integer.drop(1).toMutableList()
        val largest = DIGITS.last()
        var borrow = true
        var i = digits.size - 1
        while (borrow && i >= 0) {
            val digit = DIGITS.indexOf(digits[i]) - 1
            if (digit == -1) {
                digits[i] = largest
            } else {
                digits[i] = DIGITS[digit]
                borrow = false
            }
            i--
        }
        if (!borrow) return head.toString() + digits.joinToString("")
        if (head == 'a') return "Z$largest"
        if (head == 'A') return null
        val nextHead = head - 1
        if (nextHead < 'Z') digits.add(largest) else digits.removeAt(digits.size - 1)
        return nextHead.toString() + digits.joinToString("")
    }
}
