package mcplus.net

import mcplus.protocol.ByteReader
import mcplus.protocol.nbt.NbtReader

/**
 * Служебные пакеты игры, которые не меняют мир: каналы плагинов, бой, задержка и cookie.
 *
 * Раскладки сняты с сервера 26.3 (`javap`): `custom_payload` — идентификатор строкой и
 * остаток тела, `ping`/`pong` — int, `cookie_request` — идентификатор, `store_cookie` —
 * идентификатор и массив байт, `player_combat_kill` — int и компонент NBT.
 */

/** `custom_payload` (0x18): канал и полезная нагрузка. */
data class CustomPayload(val channel: String, val data: ByteArray) {
    override fun equals(other: Any?): Boolean =
        other is CustomPayload && channel == other.channel && data.contentEquals(other.data)

    override fun hashCode(): Int = 31 * channel.hashCode() + data.contentHashCode()
}

fun readCustomPayload(body: ByteArray): CustomPayload {
    val reader = ByteReader(body)
    val channel = reader.readString()
    return CustomPayload(channel, reader.readRemaining())
}

/** `player_combat_end` (0x43): сколько длился бой, в тиках. */
fun readCombatEnd(body: ByteArray): Int = ByteReader(body).readVarInt()

/** `player_combat_enter` (0x44): полей нет. */
fun readCombatEnter() = Unit

/** `player_combat_kill` (0x45): VarInt игрока и компонент сообщения о смерти. */
data class CombatKill(val playerId: Int, val message: String?) 

fun readCombatKill(body: ByteArray): CombatKill {
    val reader = ByteReader(body)
    val playerId = reader.readVarInt()
    val message = runCatching {
        val tag = NbtReader.read(reader)
        componentText(tag).trim().ifEmpty { null }
    }.getOrNull()
    return CombatKill(playerId, message)
}

/** `ping` (0x3E): номер, который надо вернуть в `pong`. */
fun readPing(body: ByteArray): Int = ByteReader(body).readInt()

/** `cookie_request` (0x15): идентификатор запрошенной cookie. */
fun readCookieRequest(body: ByteArray): String = ByteReader(body).readString()

/** `store_cookie` (0x7A): идентификатор и данные cookie. */
data class StoredCookie(val id: String, val payload: ByteArray) 

fun readStoreCookie(body: ByteArray): StoredCookie {
    val reader = ByteReader(body)
    val id = reader.readString()
    return StoredCookie(id, reader.readRemaining())
}

/** `low_disk_space_warning` (0x33): полей нет. */
fun readLowDiskWarning() = Unit

