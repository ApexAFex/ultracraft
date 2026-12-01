package mcplus.net

import mcplus.protocol.ByteReader
import mcplus.protocol.ByteWriter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Подсказки команд (1-08a) и свои дополнения чата (1-08b). */
class CommandSuggestionsTest {

    @Test
    fun `suggestions keep the replace range and tooltips`() {
        val body = ByteWriter()
            .writeVarInt(7)                 // transaction
            .writeVarInt(5)                 // start
            .writeVarInt(3)                 // length
            .writeVarInt(1)
            .writeString("minecraft")
            .writeBoolean(true)
            .writeByte(8)
            .writeShort("игра".toByteArray(Charsets.UTF_8).size)
            .writeBytes("игра".toByteArray(Charsets.UTF_8))
            .toByteArray()
        val answer = readCommandSuggestions(body)
        assertEquals(7, answer.transactionId)
        assertEquals(5, answer.start)
        assertEquals(3, answer.length)
        assertEquals("minecraft", answer.entries.single().text)
        assertEquals("игра", answer.entries.single().tooltip)
    }

    @Test
    fun `suggestions can be empty`() {
        val body = ByteWriter()
            .writeVarInt(1).writeVarInt(0).writeVarInt(0).writeVarInt(0)
            .toByteArray()
        assertTrue(readCommandSuggestions(body).entries.isEmpty())
    }

    @Test
    fun `request body is transaction and text`() {
        val body = commandSuggestionBody(42, "/give min")
        val reader = ByteReader(body)
        assertEquals(42, reader.readVarInt())
        assertEquals("/give min", reader.readString())
        assertEquals(0, reader.remaining)
    }

    @Test
    fun `custom completions add remove and set`() {
        val completions = CustomCompletions()
        completions.apply(CustomCompletionsUpdate(CustomCompletionsAction.ADD, listOf("a", "b")))
        assertEquals(listOf("a", "b"), completions.snapshot())
        completions.apply(CustomCompletionsUpdate(CustomCompletionsAction.REMOVE, listOf("a")))
        assertEquals(listOf("b"), completions.snapshot())
        completions.apply(CustomCompletionsUpdate(CustomCompletionsAction.SET, listOf("c")))
        assertEquals(listOf("c"), completions.snapshot())
    }

    @Test
    fun `custom completions packet is action and strings`() {
        val body = ByteWriter()
            .writeVarInt(CustomCompletionsAction.SET)
            .writeVarInt(2)
            .writeString("/home")
            .writeString("/spawn")
            .toByteArray()
        val update = readCustomChatCompletions(body)
        assertEquals(CustomCompletionsAction.SET, update.action)
        assertEquals(listOf("/home", "/spawn"), update.entries)
    }
}
