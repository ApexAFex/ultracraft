package mcplus.net

import mcplus.protocol.ByteReader
import mcplus.protocol.ByteWriter
import mcplus.protocol.PalettedContainer
import mcplus.protocol.ProtocolException
import mcplus.protocol.nbt.NbtReader
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Пакеты этапа 1, которых не было в первых двух порциях (раунд 131).
 *
 * Каждый разборщик сверен с байткодом сервера 26.3 (`javap -p -c`): порядок полей
 * в `STREAM_CODEC` и есть порядок на проводе. Общие правила:
 *
 * - `readVarInt` — VarInt, `readString` — VarInt-длина и UTF-8;
 * - компонент текста — NBT без префикса типа (так его пишет `ComponentSerialization`);
 * - `Either` в `FriendlyByteBuf` — boolean, затем левая (true) или правая (false) ветвь.
 */

// --- server_links (0x8C) и custom_report_details (0x8B) -----------------------------

/** Одна ссылка сервера: известный тип либо своё название, плюс адрес. */
data class ServerLinkEntry(
    /** Имя известного типа (`help` обычно в верхнем регистре), null у своего названия. */
    val knownType: String?,
    val customName: StyledText?,
    val url: String,
) {
    /** Подпись для экрана: своё название либо имя типа, как его прислал сервер. */
    val label: String get() = customName?.text ?: knownType ?: "ссылка"
}

/** Известные типы ссылок (`ServerLinks.KnownLinkType`), индекс — номер на проводе. */
val SERVER_LINK_TYPES: List<String> = listOf(
    "report_bug",
    "community_guidelines",
    "support",
    "status",
    "feedback",
    "community",
    "website",
    "forums",
    "news",
    "announcements",
)

/**
 * `server_links` (0x8C): список ссылок.
 *
 * Тело: VarInt количество, затем для каждой ссылки `Either<KnownLinkType, Component>` —
 * boolean, VarInt номер типа либо NBT-компонент, — и строка URL.
 */
fun readServerLinks(body: ByteArray): List<ServerLinkEntry> {
    val reader = ByteReader(body)
    val count = reader.readVarInt()
    if (count !in 0..MAX_SERVER_LINKS) throw ProtocolException("Ссылок сервера: $count")
    return ArrayList<ServerLinkEntry>(count).apply {
        repeat(count) {
            val known = if (reader.readBoolean()) {
                val id = reader.readVarInt()
                SERVER_LINK_TYPES.getOrNull(id) ?: "link#$id"
            } else {
                null
            }
            val custom = if (known == null) {
                val tag = NbtReader.read(reader)
                StyledText(componentRuns(tag))
            } else {
                null
            }
            add(ServerLinkEntry(known, custom, reader.readString(MAX_SERVER_LINK_URL)))
        }
    }
}

/** `custom_report_details` (0x8B): пары «ключ → значение» для отчёта о чате. */
fun readCustomReportDetails(body: ByteArray): Map<String, String> {
    val reader = ByteReader(body)
    val count = reader.readVarInt()
    if (count !in 0..MAX_REPORT_DETAILS) throw ProtocolException("Строк отчёта: $count")
    val details = LinkedHashMap<String, String>(count)
    repeat(count) {
        val key = reader.readString(MAX_REPORT_KEY)
        val value = reader.readString(MAX_REPORT_VALUE)
        details[key] = value
    }
    return details
}

// --- waypoint (0x8D) ---------------------------------------------------------------

/** Операции `ClientboundTrackedWaypointPacket.Operation`: TRACK, UNTRACK, UPDATE. */
object WaypointOperation {
    const val TRACK = 0
    const val UNTRACK = 1
    const val UPDATE = 2
}

/** Вид метки (`TrackedWaypoint.Type`): пустая, точка, чанк или азимут. */
object WaypointType {
    const val EMPTY = 0
    const val VEC3I = 1
    const val CHUNK = 2
    const val AZIMUTH = 3
}

/**
 * Обновление метки-локатора.
 *
 * Идентификатор — UUID владельца либо строковое имя (например, у метки от команды).
 * Для чанка координаты — центр чанка по XZ, высота неизвестна. Для азимута задан угол.
 */
data class WaypointUpdate(
    val operation: Int,
    val id: String,
    val uuid: UUID?,
    val name: String?,
    val style: String,
    val color: Int?,
    val type: Int,
    val x: Double?,
    val y: Double?,
    val z: Double?,
    val azimuth: Float?,
)

/**
 * `waypoint` (0x8D): операция, метка и её координаты.
 *
 * Тело: VarInt операция; `Either<UUID, String>` (boolean + UUID или строка);
 * иконка — строка стиля и необязательный цвет (boolean + int); VarInt вид;
 * содержимое: три VarInt для точки, два VarInt для чанка либо float для азимута.
 * У пустой метки содержимого нет.
 */
fun readWaypoint(body: ByteArray): WaypointUpdate {
    val reader = ByteReader(body)
    val operation = reader.readVarInt()
    val hasUuid = reader.readBoolean()
    val uuid = if (hasUuid) reader.readUuid() else null
    val name = if (hasUuid) null else reader.readString(MAX_WAYPOINT_NAME)
    val style = reader.readString(MAX_WAYPOINT_STYLE)
    val color = if (reader.readBoolean()) reader.readInt() else null
    val type = reader.readVarInt()

    var x: Double? = null
    var y: Double? = null
    var z: Double? = null
    var azimuth: Float? = null
    when (type) {
        WaypointType.VEC3I -> {
            x = reader.readVarInt().toDouble()
            y = reader.readVarInt().toDouble()
            z = reader.readVarInt().toDouble()
        }
        WaypointType.CHUNK -> {
            // ChunkPos пишется двумя int: X и Z. Для стрелки берём центр чанка.
            x = reader.readVarInt() * 16.0 + 8.0
            z = reader.readVarInt() * 16.0 + 8.0
        }
        WaypointType.AZIMUTH -> azimuth = reader.readFloat()
        WaypointType.EMPTY -> Unit
        else -> throw ProtocolException("Вид метки: $type")
    }
    return WaypointUpdate(
        operation = operation,
        id = uuid?.toString() ?: name ?: "",
        uuid = uuid,
        name = name,
        style = style,
        color = color,
        type = type,
        x = x,
        y = y,
        z = z,
        azimuth = azimuth,
    )
}

/** Набор меток: TRACK добавляет, UPDATE меняет существующую, UNTRACK удаляет. */
class Waypoints {
    private val byId = ConcurrentHashMap<String, WaypointUpdate>()

    val size: Int get() = byId.size

    fun snapshot(): List<WaypointUpdate> = byId.values.toList()

    /** @return true, если набор изменился. */
    fun apply(update: WaypointUpdate): Boolean = when (update.operation) {
        WaypointOperation.TRACK -> {
            byId[update.id] = update
            true
        }
        WaypointOperation.UPDATE -> {
            val existed = byId.containsKey(update.id)
            if (existed) byId[update.id] = update
            existed
        }
        WaypointOperation.UNTRACK -> {
            val existed = byId.remove(update.id) != null
            if (!existed) {
                // Пустая метка при отмене приходит без координат; удаляем по id.
                byId.remove(update.id)
            }
            existed
        }
        else -> false
    }
}

// --- set_camera (0x5F) и прочее о камере/мире ----------------------------------------

/** `set_camera` (0x5F): за кем наблюдать; номер 0 (или свой) — вернуть свою камеру. */
fun readSetCamera(body: ByteArray): Int = ByteReader(body).readVarInt()

/** Точка возрождения по умолчанию: измерение, позиция и углы. */
data class DefaultSpawnPoint(
    val dimension: String,
    val x: Int,
    val y: Int,
    val z: Int,
    val yaw: Float,
    val pitch: Float,
)

/**
 * `set_default_spawn_position` (0x63): `GlobalPos` (измерение строкой и упакованная
 * позиция) и два float — угол обзора и наклон.
 */
fun readDefaultSpawn(body: ByteArray): DefaultSpawnPoint {
    val reader = ByteReader(body)
    val dimension = reader.readString(MAX_DIMENSION)
    val packed = reader.readLong()
    val x = (packed shr 38).toInt()
    val z = (packed shl 26 shr 38).toInt()
    val y = (packed shl 52 shr 52).toInt()
    return DefaultSpawnPoint(dimension, x, y, z, reader.readFloat(), reader.readFloat())
}

/** `set_simulation_distance` (0x71): радиус симуляции в чанках. */
fun readSimulationDistance(body: ByteArray): Int = ByteReader(body).readVarInt()

/** `projectile_power` (0x8A): номер снаряда и сила ускорения. */
data class ProjectilePower(val entityId: Int, val acceleration: Double)

fun readProjectilePower(body: ByteArray): ProjectilePower {
    val reader = ByteReader(body)
    return ProjectilePower(reader.readVarInt(), reader.readDouble())
}

/**
 * `ping_request` (0x26): тело — одно **long** время отправки.
 *
 * Не int: сервер отвечает на `long` тем же значением и иначе рвёт соединение
 * ошибкой декодирования (проверено живым прогоном: `Failed to decode packet
 * 'serverbound/minecraft:ping_request'`).
 */
fun pingRequestBody(time: Long): ByteArray = ByteWriter().writeLong(time).toByteArray()

/** `pong_response` (0x3F): то же long-время, что было в запросе. */
fun readPongResponse(body: ByteArray): Long = ByteReader(body).readLong()

// --- chat: disguised_chat (0x21) и delete_chat (0x1F) --------------------------------

/** Замаскированное сообщение: имя из привязанного типа чата и текст. */
data class DisguisedChat(val name: String, val message: StyledText)

/**
 * `disguised_chat` (0x21): сообщение и `ChatType.Bound`.
 *
 * `Bound` пишется как VarInt номер типа, NBT-компонент имени и необязательный
 * NBT-компонент получателя (boolean + компонент). Формат самого типа чата нам не нужен:
 * для строки чата достаточно имени.
 */
fun readDisguisedChat(body: ByteArray): DisguisedChat {
    val reader = ByteReader(body)
    val message = StyledText(componentRuns(NbtReader.read(reader)))
    reader.readVarInt() // chat type id
    val name = componentText(NbtReader.read(reader))
    if (reader.readBoolean()) NbtReader.read(reader) // target name, для строки не нужен
    return DisguisedChat(name.ifBlank { "сервер" }, message)
}

/**
 * `delete_chat` (0x1F): ссылка на подпись удаляемого сообщения.
 *
 * `MessageSignature.Packed` пишется как VarInt `id + 1`; значение `-1` означает, что
 * следом идут полные 256 байт подписи. У нас есть только второй путь и номер в очереди
 * подписей — этого хватает, чтобы убрать уже показанную строку.
 */
data class DeleteChat(val signatureId: Int?, val signatureHex: String?)

fun readDeleteChat(body: ByteArray): DeleteChat {
    val reader = ByteReader(body)
    val packed = reader.readVarInt() - 1
    if (packed == -1) {
        val signature = reader.readBytes(SIGNATURE_BYTES)
        return DeleteChat(null, signature.joinToString("") { "%02x".format(it) })
    }
    return DeleteChat(packed, null)
}

// --- chunks_biomes (0x0D) -----------------------------------------------------------

/**
 * Биомы одного чанка: координаты и тело палитровых контейнеров (по одному на секцию).
 *
 * Разбор контейнеров отложен: число секций знает мир, а не [Session].
 */
data class BiomeUpdate(val chunkX: Int, val chunkZ: Int, val data: ByteArray)

/**
 * `chunks_biomes` (0x0D): список чанков с новыми биомами.
 *
 * Тело: VarInt количество, затем для каждого чанка упакованный ChunkPos (long) и массив
 * байт палитровых контейнеров. Раньше список читался как один чанк — из-за этого длина
 * «съезжала» и разбор падал на нехватке байт (живой прогон, раунд 131).
 */
fun readBiomeUpdates(body: ByteArray): List<BiomeUpdate> {
    val reader = ByteReader(body)
    val count = reader.readVarInt()
    if (count !in 0..MAX_BIOME_CHUNKS) throw ProtocolException("Чанков с биомами: $count")
    return List(count) {
        // ChunkPos на проводе — один упакованный long: X в старших 32 битах, Z в младших.
        val packed = reader.readLong()
        val length = reader.readVarInt()
        if (length !in 0..MAX_BIOME_BYTES) throw ProtocolException("Биомы чанка: $length байт")
        BiomeUpdate(
            chunkX = (packed shr 32).toInt(),
            chunkZ = packed.toInt(),
            data = reader.readBytes(length),
        )
    }
}

/** `move_vehicle` (0x3A): позиция и углы транспорта (`PositionAndRotation`). */
data class VehicleMove(
    val x: Double,
    val y: Double,
    val z: Double,
    val yaw: Float,
    val pitch: Float,
)

fun readVehicleMove(body: ByteArray): VehicleMove {
    val reader = ByteReader(body)
    // Vec3 в сетевом коде — три double, затем два float углов.
    return VehicleMove(
        x = reader.readDouble(),
        y = reader.readDouble(),
        z = reader.readDouble(),
        yaw = reader.readFloat(),
        pitch = reader.readFloat(),
    )
}

/** `mount_screen_open` (0x2A): окно, число колонок инвентаря и сущность. */
data class MountScreen(val containerId: Int, val columns: Int, val entityId: Int)

fun readMountScreen(body: ByteArray): MountScreen {
    val reader = ByteReader(body)
    return MountScreen(reader.readVarInt(), reader.readVarInt(), reader.readVarInt())
}

/** `open_sign_editor` (0x3D): позиция таблички и сторона (лицевая/обратная). */
data class SignEditor(val x: Int, val y: Int, val z: Int, val front: Boolean)

fun readOpenSignEditor(body: ByteArray): SignEditor {
    val reader = ByteReader(body)
    val position = reader.readPosition()
    return SignEditor(position.x, position.y, position.z, reader.readBoolean())
}

/** `set_chunk_cache_center` (0x60): центр кеша чанков, X и Z. */
fun readChunkCacheCenter(body: ByteArray): Pair<Int, Int> {
    val reader = ByteReader(body)
    return reader.readVarInt() to reader.readVarInt()
}

/**
 * `resource_pack_push` (0x52): набор ресурсов, который предлагает сервер.
 *
 * Тело: UUID, URL, хеш, флаг «обязательный» и необязательный компонент-подсказка.
 */
data class ResourcePackRequest(
    val id: java.util.UUID,
    val url: String,
    val hash: String,
    val required: Boolean,
    val prompt: String?,
)

fun readResourcePackPush(body: ByteArray): ResourcePackRequest {
    val reader = ByteReader(body)
    val id = reader.readUuid()
    val url = reader.readString(MAX_RESOURCE_PACK_URL)
    val hash = reader.readString(MAX_RESOURCE_PACK_HASH)
    val required = reader.readBoolean()
    val prompt = if (reader.readBoolean()) componentText(NbtReader.read(reader)) else null
    return ResourcePackRequest(id, url, hash, required, prompt)
}

/** `resource_pack_pop` (0x51): снять набор; null — снять все. */
fun readResourcePackPop(body: ByteArray): java.util.UUID? {
    val reader = ByteReader(body)
    return if (reader.readBoolean()) reader.readUuid() else null
}

/** Ответ на набор ресурсов: UUID и действие (1 — отказ). */
fun resourcePackDeclineBody(id: java.util.UUID): ByteArray =
    ByteWriter().writeUuid(id).writeVarInt(1).toByteArray()

private const val MAX_RESOURCE_PACK_URL = 32_767
private const val MAX_RESOURCE_PACK_HASH = 40

/** `transfer` (0x84): адрес сервера, на который переводит текущий. */
data class TransferTarget(val host: String, val port: Int)

fun readTransferTarget(body: ByteArray): TransferTarget {
    val reader = ByteReader(body)
    return TransferTarget(reader.readString(MAX_TRANSFER_HOST), reader.readVarInt())
}

private const val MAX_TRANSFER_HOST = 255

/** `open_book` (0x3B): номер руки (0 — основная, 1 — вторая). */
fun readOpenBook(body: ByteArray): Int = ByteReader(body).readVarInt()

/**
 * `seen_advancements` (0x33): действие и, для «открыл вкладку», её идентификатор.
 *
 * Действия в порядке enum сервера: 0 — OPENED_TAB, 1 — CLOSED_SCREEN.
 */
fun seenAdvancementsBody(tab: String?): ByteArray =
    if (tab == null) {
        ByteWriter().writeVarInt(1).toByteArray()
    } else {
        ByteWriter().writeVarInt(0).writeString(tab).toByteArray()
    }
fun parseBiomeSections(data: ByteArray, sectionCount: Int): List<IntArray> {
    val reader = ByteReader(data)
    val sections = List(sectionCount) {
        val container = PalettedContainer.read(reader, SECTION_BIOME_COUNT, 3)
        IntArray(SECTION_BIOME_COUNT) { index -> container.get(index) }
    }
    // extractChunkData в сервере дописывает ровно все секции: остаток — признак сдвига.
    if (reader.remaining != 0) {
        throw ProtocolException("После биомов осталось ${reader.remaining} байт")
    }
    return sections
}

/** Строка для F3: сколько меток и ближайшая к камере, если есть. */
fun waypointLabel(waypoints: List<WaypointUpdate>, x: Double, y: Double, z: Double): String? {
    val located = waypoints.filter { it.x != null && it.z != null }
    if (located.isEmpty()) return null
    val nearest = located.minByOrNull { waypoint ->
        val dx = waypoint.x!! - x
        val dy = (waypoint.y ?: y) - y
        val dz = waypoint.z!! - z
        dx * dx + dy * dy + dz * dz
    } ?: return null
    val dx = nearest.x!! - x
    val dy = (nearest.y ?: y) - y
    val dz = nearest.z!! - z
    val distance = kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)
    return "%.0f м".format(distance)
}

private const val MAX_SERVER_LINKS = 64
private const val MAX_SERVER_LINK_URL = 2048
private const val MAX_REPORT_DETAILS = 32
private const val MAX_REPORT_KEY = 128
private const val MAX_REPORT_VALUE = 4096
private const val MAX_WAYPOINT_NAME = 256
private const val MAX_WAYPOINT_STYLE = 256
private const val MAX_DIMENSION = 256
private const val MAX_BIOME_BYTES = 2_097_152
private const val MAX_BIOME_CHUNKS = 1024
private const val SECTION_BIOME_COUNT = 64
private const val SIGNATURE_BYTES = 256


