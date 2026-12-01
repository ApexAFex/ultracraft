package mcplus.net

import mcplus.protocol.ByteReader
import mcplus.protocol.ByteWriter
import mcplus.protocol.ProtocolException
import mcplus.protocol.nbt.NbtReader

/**
 * `command_suggestions` (0x0F): ответ сервера на запрос подсказок.
 *
 * `transactionId` возвращается как есть; `start` и `length` — позиция заменяемого куска
 * в строке, которую мы отправили. Ваниль использует их, чтобы вставить подсказку ровно
 * туда, где стоит курсор, а не «в последнее слово».
 */
data class CommandSuggestions(
    val transactionId: Int,
    val start: Int,
    val length: Int,
    val entries: List<CommandSuggestionEntry>,
)

/** Один вариант подсказки: текст и необязательная подсказка-компонент. */
data class CommandSuggestionEntry(val text: String, val tooltip: String?)

/** `command_suggestion` (serverbound 0x0F): номер транзакции и текущая строка. */
fun commandSuggestionBody(transactionId: Int, text: String): ByteArray =
    ByteWriter()
        .writeVarInt(transactionId)
        .writeString(text, MAX_COMMAND_TEXT)
        .toByteArray()

fun readCommandSuggestions(body: ByteArray): CommandSuggestions {
    val reader = ByteReader(body)
    val transactionId = reader.readVarInt()
    val start = reader.readVarInt()
    val length = reader.readVarInt()
    val count = reader.readVarInt()
    if (count !in 0..MAX_SUGGESTIONS) throw ProtocolException("Подсказок: $count")
    val entries = ArrayList<CommandSuggestionEntry>(count)
    repeat(count) {
        val text = reader.readString(MAX_COMMAND_TEXT)
        val tooltip = if (reader.readBoolean()) componentText(NbtReader.read(reader)) else null
        entries += CommandSuggestionEntry(text, tooltip)
    }
    return CommandSuggestions(transactionId, start, length, entries)
}

/** Действия `custom_chat_completions`: добавить, убрать или заменить весь набор. */
object CustomCompletionsAction {
    const val ADD = 0
    const val REMOVE = 1
    const val SET = 2
}

/** `custom_chat_completions` (0x17): свои варианты дополнения чата. */
data class CustomCompletionsUpdate(val action: Int, val entries: List<String>)

fun readCustomChatCompletions(body: ByteArray): CustomCompletionsUpdate {
    val reader = ByteReader(body)
    val action = reader.readVarInt()
    if (action !in 0..2) throw ProtocolException("Действие дополнений: $action")
    val count = reader.readVarInt()
    if (count !in 0..MAX_SUGGESTIONS) throw ProtocolException("Дополнений: $count")
    return CustomCompletionsUpdate(action, List(count) { reader.readString(MAX_COMMAND_TEXT) })
}

/** Набор своих дополнений: сервер может добавлять, убирать и заменять его целиком. */
class CustomCompletions {
    private val entries = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun snapshot(): List<String> = entries.sorted()

    fun apply(update: CustomCompletionsUpdate) {
        when (update.action) {
            CustomCompletionsAction.ADD -> entries += update.entries
            CustomCompletionsAction.REMOVE -> entries -= update.entries.toSet()
            CustomCompletionsAction.SET -> {
                entries.clear()
                entries += update.entries
            }
        }
    }
}

private const val MAX_SUGGESTIONS = 4096
private const val MAX_COMMAND_TEXT = 32_767
