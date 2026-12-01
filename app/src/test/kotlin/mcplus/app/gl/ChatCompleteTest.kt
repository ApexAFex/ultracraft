package mcplus.app.gl

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Дополнение имени игрока по Tab в строке чата. */
class ChatCompleteTest {

    @Test
    fun `a unique prefix is completed and a space is added`() {
        val chat = ChatInput()
        chat.openChat()
        chat.type('m')
        chat.type('c')
        assertTrue(chat.complete(listOf("mcplus", "гость")))
        assertEquals("mcplus ", chat.text)
    }

    @Test
    fun `an ambiguous prefix changes nothing`() {
        val chat = ChatInput()
        chat.openChat()
        chat.type('m')
        assertFalse(chat.complete(listOf("mcplus", "masha")))
        assertEquals("m", chat.text)
    }

    @Test
    fun `only the last word is completed`() {
        val chat = ChatInput()
        chat.openChat()
        for (character in "msg mc") chat.type(character)
        assertTrue(chat.complete(listOf("mcplus")))
        assertEquals("msg mcplus ", chat.text)
    }

    @Test
    fun `server suggestion replaces its own range`() {
        val chat = ChatInput()
        chat.openCommand()
        for (character in "give min") chat.type(character)
        // Сервер сказал: заменить 3 символа с позиции 6 («min») на «minecraft:stone».
        assertTrue(chat.applySuggestion(6, 3, "minecraft:stone"))
        assertEquals("/give minecraft:stone", chat.text)
    }

    @Test
    fun `a range outside the line is clamped`() {
        val chat = ChatInput()
        chat.openCommand()
        for (character in "g") chat.type(character)
        assertTrue(chat.applySuggestion(0, 99, "give"))
        assertEquals("give", chat.text)
    }
}
