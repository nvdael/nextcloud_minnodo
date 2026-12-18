package nu.vandael.minnodo.ui.common

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The same cases as those of splitEmoji in the web client's model/lists.test.ts. */
@RunWith(AndroidJUnit4::class)
class ListNameTest {
    @Test
    fun takesTheEmojiFromTheStartOfAName() {
        for ((name, emoji, text) in listOf(
            Triple("🛒 Groceries", "🛒", "Groceries"),
            Triple("🛒Groceries", "🛒", "Groceries"),
            Triple("👨‍👩‍👧 Family", "👨‍👩‍👧", "Family"),
            Triple("🇳🇱 Holland", "🇳🇱", "Holland"),
            Triple("❤️ Love", "❤️", "Love"),
        )) {
            assertEquals(name, ListName(emoji, text), splitEmoji(name))
        }
    }

    @Test
    fun leavesOtherNamesAlone() {
        for (name in listOf("Groceries", "1 thing", "", "🛒")) {
            assertEquals(name, ListName(null, name), splitEmoji(name))
        }
    }
}
