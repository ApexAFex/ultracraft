package mcplus.net

import mcplus.protocol.ByteReader

/**
 * Разбор пакетов этапа 0: телепорт, пачка блоков, выгрузка чанка, импульс, взмах и поворот.
 *
 * Раскладки сняты с сервера 26.3 через `javap` (классы `Clientbound*Packet`), а не по памяти:
 * у `teleport_entity` это `PositionMoveRotation` и **фиксированный int** набора `Relative`,
 * у `entity_position_sync` — `PositionPath` с типом 0 (точка) или 1 (шаги).
 */

/** Куда встала сущность после `teleport_entity`: позиция, скорость и флаги `Relative`. */
data class TeleportPlacement(
    val id: Int,
    val x: Double,
    val y: Double,
    val z: Double,
    val velocityX: Double,
    val velocityY: Double,
    val velocityZ: Double,
    val yaw: Float,
    val pitch: Float,
    val relatives: Int,
    val onGround: Boolean,
)

/**
 * `teleport_entity` (0x80): VarInt id, `PositionMoveRotation` (позиция, скорость, углы),
 * int с битами `Relative`, boolean «на земле».
 */
fun readTeleportEntity(body: ByteArray): TeleportPlacement {
    val reader = ByteReader(body)
    val id = reader.readVarInt()
    val x = reader.readDouble()
    val y = reader.readDouble()
    val z = reader.readDouble()
    val velocityX = reader.readDouble()
    val velocityY = reader.readDouble()
    val velocityZ = reader.readDouble()
    val yaw = reader.readFloat()
    val pitch = reader.readFloat()
    val relatives = reader.readInt()
    val onGround = reader.remaining > 0 && reader.readBoolean()
    return TeleportPlacement(id, x, y, z, velocityX, velocityY, velocityZ, yaw, pitch, relatives, onGround)
}

/** `entity_position_sync` (0x23): VarInt id, `PositionPath`, два float и boolean. */
data class PositionSync(
    val id: Int,
    val x: Double,
    val y: Double,
    val z: Double,
    val yaw: Float,
    val pitch: Float,
    val onGround: Boolean,
    /** true — путь шагами; конечная точка всё равно в [x], [y], [z]. */
    val stepped: Boolean,
)

fun readEntityPositionSync(body: ByteArray): PositionSync {
    val reader = ByteReader(body)
    val id = reader.readVarInt()
    val type = reader.readVarInt()
    var endX = 0.0
    var endY = 0.0
    var endZ = 0.0
    var stepped = false
    when (type) {
        // PositionPath.Type: 0 — LINEAR, 1 — STEPPED. Проверено по javap (`BY_ID`).
        0 -> {
            endX = reader.readDouble()
            endY = reader.readDouble()
            endZ = reader.readDouble()
        }
        1 -> {
            stepped = true
            val count = reader.readVarInt()
            require(count in 0..1024) { "Шагов пути: $count" }
            repeat(count) {
                // PositionStep: точка и смещение в тиках.
                val stepX = reader.readDouble()
                val stepY = reader.readDouble()
                val stepZ = reader.readDouble()
                reader.readVarInt()
                endX = stepX
                endY = stepY
                endZ = stepZ
            }
        }
        else -> throw mcplus.protocol.ProtocolException("Тип пути позиции: $type")
    }
    val yaw = reader.readFloat()
    val pitch = reader.readFloat()
    val onGround = reader.remaining > 0 && reader.readBoolean()
    return PositionSync(id, endX, endY, endZ, yaw, pitch, onGround, stepped)
}

/** Одно изменение блока: мировые координаты и номер состояния. */
data class BlockChangeAt(val x: Int, val y: Int, val z: Int, val state: Int)

/** `section_blocks_update` (0x56): секция long, счётчик и пары «позиция + состояние». */
data class SectionBlocksUpdate(
    val sectionX: Int,
    val sectionY: Int,
    val sectionZ: Int,
    val changes: List<BlockChangeAt>,
)

fun readSectionBlocksUpdate(body: ByteArray): SectionBlocksUpdate {
    val reader = ByteReader(body)
    val packed = reader.readLong()
    // SectionPos: x — биты 42..63, z — 20..41, y — 0..19 (проверено по javap SectionPos.x/y/z).
    val sectionX = (packed shr 42).toInt()
    val sectionZ = (packed shl 22 shr 42).toInt()
    val sectionY = (packed shl 44 shr 44).toInt()
    val count = reader.readVarInt()
    require(count in 0..4096) { "Изменений в секции: $count" }
    val changes = ArrayList<BlockChangeAt>(count)
    repeat(count) {
        val entry = reader.readVarLong()
        val state = (entry ushr 12).toInt()
        val local = (entry and 0xFFF).toInt()
        val x = local and 15
        val z = (local shr 4) and 15
        val y = (local shr 8) and 15
        changes += BlockChangeAt(
            sectionX * 16 + x,
            sectionY * 16 + y,
            sectionZ * 16 + z,
            state,
        )
    }
    return SectionBlocksUpdate(sectionX, sectionY, sectionZ, changes)
}

/** `add_transient_block` (0x25): позиция и номер состояния временного блока. */
data class TransientBlock(val x: Int, val y: Int, val z: Int, val state: Int)

fun readAddTransientBlock(body: ByteArray): TransientBlock {
    val reader = ByteReader(body)
    val position = reader.readPosition()
    val state = reader.readVarInt()
    return TransientBlock(position.x, position.y, position.z, state)
}

/** `forget_level_chunk` (0x26): координаты чанка одним long (`ChunkPos`). */
data class ChunkPosition(val x: Int, val z: Int)

fun readForgetLevelChunk(body: ByteArray): ChunkPosition {
    val reader = ByteReader(body)
    val packed = reader.readLong()
    return ChunkPosition(packed.toInt(), (packed shr 32).toInt())
}

/** `set_entity_motion` (0x67): VarInt id и три short скорости, делённые на 8000. */
data class EntityMotion(val id: Int, val velocityX: Double, val velocityY: Double, val velocityZ: Double)

fun readEntityMotion(body: ByteArray): EntityMotion {
    val reader = ByteReader(body)
    val id = reader.readVarInt()
    val x = reader.readShort() / MOTION_SCALE
    val y = reader.readShort() / MOTION_SCALE
    val z = reader.readShort() / MOTION_SCALE
    return EntityMotion(id, x, y, z)
}

/** Знаменатель `Vec3.LP_STREAM_CODEC`: short * 1/8000. */
const val MOTION_SCALE = 8000.0

/** `swing_animation` (0x7B): VarInt id, VarInt рука, тип взмаха и длительность в тиках. */
data class SwingAnimationPacket(val id: Int, val hand: Int, val type: Int, val duration: Int)

fun readSwingAnimation(body: ByteArray): SwingAnimationPacket {
    val reader = ByteReader(body)
    val id = reader.readVarInt()
    val hand = reader.readVarInt()
    val type = reader.readVarInt()
    val duration = reader.readVarInt()
    return SwingAnimationPacket(id, hand, type, duration)
}

/**
 * `player_look_at` (0x48): якорь отправителя, точка, флаг «сущность» и (если да) её id
 * и якорь получателя.
 */
data class PlayerLookAt(
    val fromAnchor: Int,
    val x: Double,
    val y: Double,
    val z: Double,
    val atEntity: Boolean,
    val entityId: Int,
    val toAnchor: Int,
)

fun readPlayerLookAt(body: ByteArray): PlayerLookAt {
    val reader = ByteReader(body)
    val fromAnchor = reader.readVarInt()
    val x = reader.readDouble()
    val y = reader.readDouble()
    val z = reader.readDouble()
    val atEntity = reader.readBoolean()
    var entityId = 0
    var toAnchor = 0
    if (atEntity) {
        entityId = reader.readVarInt()
        toAnchor = reader.readVarInt()
    }
    return PlayerLookAt(fromAnchor, x, y, z, atEntity, entityId, toAnchor)
}

/** `player_rotation` (0x4A): углы и флаги «относительно» для каждого. */
data class PlayerRotationPacket(
    val yaw: Float,
    val relativeYaw: Boolean,
    val pitch: Float,
    val relativePitch: Boolean,
)

fun readPlayerRotation(body: ByteArray): PlayerRotationPacket {
    val reader = ByteReader(body)
    val yaw = reader.readFloat()
    val relativeYaw = reader.readBoolean()
    val pitch = reader.readFloat()
    val relativePitch = reader.readBoolean()
    return PlayerRotationPacket(yaw, relativeYaw, pitch, relativePitch)
}

/** Биты набора `Relative` из `teleport_entity`. */
object RelativeBits {
    const val X = 1
    const val Y = 2
    const val Z = 4
    const val YAW = 8
    const val PITCH = 16
}
