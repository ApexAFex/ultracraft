package mcplus.net

import mcplus.protocol.ByteReader
import mcplus.protocol.ByteWriter
import mcplus.protocol.nbt.NbtReader
import java.util.UUID

/** Одна строка чата: текст и время получения (по нему считается затухание). */
data class ChatLine(
    val text: String,
    val atNanos: Long,
    /** Цвет каждого куска; пустой список — рисовать белым. */
    val runs: List<StyledRun> = emptyList(),
    /** Номер подписи в нашей очереди: по нему `delete_chat` находит строку. */
    val signatureId: Int? = null,
    /** Полная подпись (hex): второй способ найти сообщение при удалении. */
    val signatureHex: String? = null,
)

/**
 * История чата: последние [capacity] строк.
 *
 * Живёт в [Session], а не в рендере: сообщения приходят в потоке сети, а читаются в кадре.
 */
class ChatLog(private val capacity: Int = 200) {

    private val lines = ArrayDeque<ChatLine>(capacity)

    val size: Int get() = synchronized(lines) { lines.size }

    fun add(text: String, atNanos: Long = System.nanoTime()) {
        add(StyledText.plain(text), atNanos)
    }

    fun add(
        styled: StyledText,
        atNanos: Long = System.nanoTime(),
        signatureId: Int? = null,
        signatureHex: String? = null,
    ) {
        val clean = styled.text.trim()
        if (clean.isEmpty()) return
        synchronized(lines) {
            lines.addLast(ChatLine(clean, atNanos, styled.runs, signatureId, signatureHex))
            while (lines.size > capacity) lines.removeFirst()
        }
    }

    /**
     * Удаляет строку по подписи (`delete_chat`).
     *
     * Сервер присылает либо номер подписи в очереди, либо полные 256 байт. Ищем
     * с конца: удаляется обычно только что показанное сообщение.
     *
     * @return true, если строка была и её убрали.
     */
    fun remove(signatureId: Int?, signatureHex: String?): Boolean {
        if (signatureId == null && signatureHex == null) return false
        synchronized(lines) {
            val matched = lines.lastOrNull { line ->
                (signatureId != null && line.signatureId == signatureId) ||
                    (signatureHex != null && line.signatureHex == signatureHex)
            } ?: return false
            lines.remove(matched)
            return true
        }
    }

    fun snapshot(): List<ChatLine> = synchronized(lines) { lines.toList() }

    fun clear() = synchronized(lines) { lines.clear() }
}

/**
 * `System Chat` (0x7C): компонент в NBT и флаг «это строка над хотбаром».
 *
 * Action bar (overlay = true) — отдельное место на экране, им занимается HUD позже,
 * поэтому здесь такие сообщения отбрасываются.
 */
internal fun readSystemChat(body: ByteArray): String? {
    val reader = ByteReader(body)
    val tag = NbtReader.read(reader)
    val overlay = reader.remaining > 0 && reader.readBoolean()
    if (overlay) return null
    return componentText(tag).trim().ifEmpty { null }
}

/**
 * `System Chat` с цветами: текст и куски по цветам. Строку над хотбаром (`overlay`)
 * по-прежнему отдаёт отдельный пакет, поэтому здесь она отбрасывается.
 */
internal fun readSystemChatStyled(body: ByteArray): StyledText? {
    val reader = ByteReader(body)
    val tag = NbtReader.read(reader)
    val overlay = reader.remaining > 0 && reader.readBoolean()
    if (overlay) return null
    val runs = componentRuns(tag)
    if (runs.isEmpty()) return null
    return StyledText(runs)
}

/**
 * `Player Chat` (0x42): подписанное сообщение игрока.
 *
 * Читаем начало пакета: отправителя, номер сообщения в цепочке отправителя и текст.
 * Полная подпись (256 байт) сохраняется только если она есть: по ней `delete_chat`
 * может убрать строку. Остальное (время, соль, маска фильтра, оформление чата) не нужно.
 */
data class PlayerChatMessage(
    val sender: UUID,
    val text: String,
    /** Номер сообщения в цепочке отправителя — второй признак для удаления. */
    val perSenderIndex: Int,
    /** Полная подпись в hex или null, если сервер её не прислал. */
    val signatureHex: String?,
)

internal fun readPlayerChat(body: ByteArray): PlayerChatMessage? {
    val reader = ByteReader(body)
    reader.readVarInt()                                   // global index
    val sender = reader.readUuid()
    val perSenderIndex = reader.readVarInt()
    val signatureHex = if (reader.readBoolean()) {
        reader.readBytes(SIGNATURE_BYTES).joinToString("") { "%02x".format(it) }
    } else {
        null
    }
    val content = reader.readString(MAX_MESSAGE)
    return PlayerChatMessage(sender, content, perSenderIndex, signatureHex)
}

/**
 * Тело `Chat` (0x09): текст, время, соль, отсутствие подписи и пустое подтверждение
 * полученных сообщений.
 *
 * Подпись не ставится: у клиента нет ключа профиля. Оффлайн-серверы такие сообщения
 * принимают; на online-серверах с обязательной подписью нужен этап 7 (чат-сессии).
 * Пустое подтверждение — это `offset = 0`, 20 нулевых бит и контрольная сумма 1:
 * в ванили сумма считается как `31 * 1 + Σ checksum(подпись)`, а для пустого набора
 * остаётся ровно 1.
 */
internal fun chatBody(message: String, millis: Long = System.currentTimeMillis()): ByteArray =
    ByteWriter()
        .writeString(message, MAX_MESSAGE)
        .writeLong(millis)
        .writeLong(0L)
        .writeBoolean(false)
        .writeVarInt(0)
        .writeByte(0).writeByte(0).writeByte(0)
        .writeByte(EMPTY_CHECKSUM)
        .toByteArray()

internal const val MAX_MESSAGE = 256
private const val SIGNATURE_BYTES = 256
private const val EMPTY_CHECKSUM = 1
