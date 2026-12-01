package mcplus.net

import mcplus.net.proto.Protocol777
import mcplus.protocol.ByteReader
import mcplus.protocol.nbt.NbtReader
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Names of the players the server has told us about (`Player Info Update`).
 *
 * The tab list is the only source of other players' names: the entity a player controls
 * carries a UUID, and the name lives here.
 *
 * Parsing is deliberately forgiving. The packet has eight independent optional sections and
 * one of them (chat session) is a nested optional structure whose shape changes between
 * releases; a body we cannot decode is dropped as a whole instead of half-applied.
 *
 * Раунд 131: добавлены отображаемое имя (компонент), флаг «в списке» и порядок в списке.
 * Без них Tab показывал скрытых игроков и игнорировал серверные ники.
 */
class PlayerList {

    private val names = ConcurrentHashMap<UUID, String>()

    /** Отображаемое имя из компонента: uuid → текст. */
    private val displayNames = ConcurrentHashMap<UUID, String>()

    private val latency = ConcurrentHashMap<UUID, Int>()

    /** Игроки, которых сервер оставил в списке (`listed`). */
    private val listed = ConcurrentHashMap.newKeySet<UUID>()

    /** Серверный порядок сортировки: uuid → число. */
    private val listOrder = ConcurrentHashMap<UUID, Int>()

    /** Ссылки на скины из свойства профиля `textures`: uuid → адрес картинки. */
    private val skins = ConcurrentHashMap<UUID, String>()

    /** У кого тонкая модель рук (`slim`, Алекс). */
    private val slim = ConcurrentHashMap.newKeySet<UUID>()

    /** Команда игрока по имени: имя игрока → имя команды. */
    private val teamOf = ConcurrentHashMap<String, String>()

    /** Цвет команды по её имени: имя команды → номер `TeamColor`. */
    private val teamColor = ConcurrentHashMap<String, Int>()

    /**
     * `Set Player Team` (0x6F): цвет и состав команды.
     *
     * Методы: 0 — создать (сразу с игроками), 1 — удалить, 2 — изменить параметры,
     * 3 — добавить игроков, 4 — убрать игроков. Цвет приходит необязательным: пусто —
     * значит «без цвета», и тогда имя рисуется обычным белым.
     */
    fun applyTeam(packet: TeamPacket) {
        when (packet.method) {
            0, 3 -> {
                packet.color?.let { teamColor[packet.name] = it } ?: teamColor.remove(packet.name)
                for (player in packet.players) teamOf[player] = packet.name
            }
            1 -> {
                teamColor.remove(packet.name)
                teamOf.entries.removeIf { it.value == packet.name }
            }
            2 -> {
                packet.color?.let { teamColor[packet.name] = it } ?: teamColor.remove(packet.name)
            }
            4 -> {
                for (player in packet.players) {
                    if (teamOf[player] == packet.name) teamOf.remove(player)
                }
            }
        }
    }

    /** Цвет команды игрока или null, если игрок без команды либо у команды нет цвета. */
    fun teamColorOf(name: String): Int? {
        val team = teamOf[name] ?: return null
        val color = teamColor[team] ?: return null
        return TeamColors.rgb(color)
    }

    val size: Int get() = names.size

    fun nameOf(uuid: UUID): String? = names[uuid]

    /** Имя для Tab: отображаемое, если сервер его прислал, иначе настоящее. */
    fun tabNameOf(uuid: UUID): String = displayNames[uuid] ?: names[uuid] ?: ""

    fun isListed(uuid: UUID): Boolean = uuid in listed

    /** Адрес скина игрока или null, если сервер его не присылал (оффлайн-режим). */
    fun skinUrl(uuid: UUID): String? = skins[uuid]

    /** Тонкая модель рук (`slim`) или обычная — как её указал сам игрок в профиле. */
    fun isSlim(uuid: UUID): Boolean = uuid in slim

    fun uuids(): Set<UUID> = names.keys.toSet()

    /** Имена игроков для табло (Tab): только те, кого сервер оставил в списке. */
    fun names(): List<String> = tabRows().map { it.first }

    /**
     * Строки Tab: имя и задержка.
     *
     * Сортировка — по серверному порядку, если он есть, иначе по имени: так Tab
     * совпадает с ванильным, где порядок задаёт `player_info_update`.
     */
    fun tabRows(): List<Pair<String, Int?>> =
        names.entries
            .filter { it.key in listed }
            .sortedWith(
                compareBy(
                    { listOrder[it.key] ?: Int.MAX_VALUE },
                    { displayNames[it.key] ?: it.value },
                ),
            )
            .map { (uuid, name) -> (displayNames[uuid] ?: name) to latency[uuid] }

    /** Имена с задержкой из `Player Info Update`; null — сервер ещё не присылал её. */
    fun namesWithLatency(): List<Pair<String, Int?>> = tabRows()

    /** @return true when the packet was understood. */
    fun onPacket(packetId: Int, body: ByteArray): Boolean = when (packetId) {
        Protocol777.Play.PLAYER_INFO -> runCatching { apply(ByteReader(body)) }.getOrDefault(false)
        Protocol777.Play.PLAYER_REMOVE -> runCatching { remove(ByteReader(body)) }.getOrDefault(false)
        else -> false
    }

    /** `Player Info Remove`: the entries are gone from the tab list, so are their names. */
    private fun remove(reader: ByteReader): Boolean {
        val count = reader.readVarInt()
        if (count < 0 || count > 1024) return false
        repeat(count) {
            val uuid = reader.readUuid()
            names.remove(uuid)
            displayNames.remove(uuid)
            latency.remove(uuid)
            listed.remove(uuid)
            listOrder.remove(uuid)
            skins.remove(uuid)
            slim.remove(uuid)
        }
        return true
    }

    private fun apply(reader: ByteReader): Boolean {
        val actions = reader.readUnsignedByte()
        val count = reader.readVarInt()
        if (count < 0 || count > 1024) return false

        val entries = ArrayList<Entry>(count)
        repeat(count) {
            val uuid = reader.readUuid()
            var name: String? = null
            var ping: Int? = null
            var shown: String? = null
            var isListed: Boolean? = null
            var order: Int? = null

            if (actions and ADD_PLAYER != 0) {
                name = reader.readString(16)
                val properties = reader.readVarInt()
                if (properties !in 0..64) return false
                repeat(properties) {
                    val propertyName = reader.readString()                     // property name
                    val propertyValue = reader.readString(32767 * 4)          // value
                    if (reader.readBoolean()) reader.readString(1024)         // signature
                    // Подпись не проверяется, но ссылка на скин берётся только с домена игры.
                    if (propertyName == "textures") {
                        SkinTextures.skin(propertyValue)?.let {
                            skins[uuid] = it.url
                            if (it.slim) slim += uuid else slim -= uuid
                        }
                    }
                }
            }
            if (actions and INITIALIZE_CHAT != 0 && reader.readBoolean()) {
                reader.readUuid()     // session id
                reader.readLong()     // expires at
                reader.readBytes(reader.readVarInt())                 // public key
                reader.readBytes(reader.readVarInt())                 // key signature
            }
            if (actions and UPDATE_GAME_MODE != 0) reader.readVarInt()
            // Флаг «в списке» — boolean, не VarInt: в байткоде сервера readBoolean.
            if (actions and UPDATE_LISTED != 0) isListed = reader.readBoolean()
            if (actions and UPDATE_LATENCY != 0) ping = reader.readVarInt()
            if (actions and UPDATE_DISPLAY_NAME != 0 && reader.readBoolean()) {
                shown = componentText(NbtReader.read(reader)).trim().ifEmpty { null }
            }
            if (actions and UPDATE_LIST_ORDER != 0) order = reader.readVarInt()
            if (actions and UPDATE_HAT != 0) reader.readBoolean()

            entries += Entry(uuid, name, ping, shown, isListed, order)
        }

        // Only touch the map once the whole packet decoded: a half-read list is worse than
        // no update at all.
        for (entry in entries) {
            with(entry) {
                if (name != null) {
                    names[uuid] = name
                    // Новый игрок по умолчанию в списке: флаг listed в этом же пакете
                    // может его скрыть, поэтому решает явное значение, если оно есть.
                    if (isListed != false) listed += uuid
                }
                if (shown != null) displayNames[uuid] = shown
                if (ping != null) latency[uuid] = ping
                if (isListed != null) {
                    if (isListed) listed += uuid else listed -= uuid
                }
                if (order != null) listOrder[uuid] = order
            }
        }
        return true
    }

    private data class Entry(
        val uuid: UUID,
        val name: String?,
        val ping: Int?,
        val shown: String?,
        val isListed: Boolean?,
        val order: Int?,
    )

    private companion object {
        const val ADD_PLAYER = 0x01
        const val INITIALIZE_CHAT = 0x02
        const val UPDATE_GAME_MODE = 0x04
        const val UPDATE_LISTED = 0x08
        const val UPDATE_LATENCY = 0x10
        const val UPDATE_DISPLAY_NAME = 0x20
        const val UPDATE_LIST_ORDER = 0x40
        const val UPDATE_HAT = 0x80
    }
}
