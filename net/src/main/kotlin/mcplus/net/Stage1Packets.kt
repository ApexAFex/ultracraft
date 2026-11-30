package mcplus.net

import mcplus.protocol.ByteReader

/**
 * Разбор пакетов этапа 1, у которых нет своего файла: подтверждение блока, перезарядка,
 * сложность, правила игры, урон, атрибуты и команды.
 *
 * Раскладки сняты с сервера 26.3 через `javap`; у `damage_event` необязательные id
 * кодируются как VarInt «id + 1» (0 — пусто), у команд параметры идут без флага
 * присутствия — его заменяет номер метода.
 */

/** `block_changed_ack` (0x04): номер подтверждённого изменения блока. */
fun readBlockChangedAck(body: ByteArray): Int = ByteReader(body).readVarInt()

/** `cooldown` (0x16): группа перезарядки (Identifier строкой) и длительность в тиках. */
data class Cooldown(val group: String, val durationTicks: Int)

fun readCooldown(body: ByteArray): Cooldown {
    val reader = ByteReader(body)
    val group = reader.readString()
    val duration = reader.readVarInt()
    return Cooldown(group, duration)
}

/** `change_difficulty` (0x0A): VarInt сложности и флаг «заблокирована». */
data class DifficultyChange(val difficulty: Int, val locked: Boolean)

fun readDifficultyChange(body: ByteArray): DifficultyChange {
    val reader = ByteReader(body)
    return DifficultyChange(reader.readVarInt(), reader.readBoolean())
}

/** `game_rule_values` (0x28): карта «правило → значение». */
fun readGameRuleValues(body: ByteArray): Map<String, String> {
    val reader = ByteReader(body)
    val count = reader.readVarInt()
    require(count in 0..1024) { "Правил игры: $count" }
    val values = LinkedHashMap<String, String>(count)
    repeat(count) {
        val key = reader.readString()
        values[key] = reader.readString()
    }
    return values
}

/**
 * `damage_event` (0x19): кто получил урон, тип урона, косвенный и прямой источник
 * (VarInt «id + 1», 0 — нет) и необязательная точка источника.
 */
data class DamageEvent(
    val entityId: Int,
    val damageTypeId: Int,
    val causeId: Int,
    val directId: Int,
    val hasPosition: Boolean,
    val x: Double,
    val y: Double,
    val z: Double,
)

fun readDamageEvent(body: ByteArray): DamageEvent {
    val reader = ByteReader(body)
    val entityId = reader.readVarInt()
    val damageType = reader.readVarInt()
    val cause = optionalEntityId(reader)
    val direct = optionalEntityId(reader)
    val hasPosition = reader.readBoolean()
    var x = 0.0
    var y = 0.0
    var z = 0.0
    if (hasPosition) {
        x = reader.readDouble()
        y = reader.readDouble()
        z = reader.readDouble()
    }
    return DamageEvent(entityId, damageType, cause, direct, hasPosition, x, y, z)
}

/** Необязательный id сущности: VarInt «id + 1», 0 — никого. */
private fun optionalEntityId(reader: ByteReader): Int {
    val raw = reader.readVarInt()
    return if (raw == 0) -1 else raw - 1
}

/** Один модификатор атрибута: имя, величина и операция. */
data class AttributeModifier(val id: String, val amount: Double, val operation: Int)

/** Значение атрибута: номер в реестре, база и модификаторы. */
data class AttributeValue(
    val attributeId: Int,
    val base: Double,
    val modifiers: List<AttributeModifier>,
)

/** `update_attributes` (0x86): id сущности и список атрибутов. */
data class AttributesUpdate(val entityId: Int, val values: List<AttributeValue>)

fun readAttributesUpdate(body: ByteArray): AttributesUpdate {
    val reader = ByteReader(body)
    val entityId = reader.readVarInt()
    val count = reader.readVarInt()
    require(count in 0..256) { "Атрибутов: $count" }
    val values = ArrayList<AttributeValue>(count)
    repeat(count) {
        val attributeId = reader.readVarInt()
        val base = reader.readDouble()
        val modifierCount = reader.readVarInt()
        require(modifierCount in 0..64) { "Модификаторов: $modifierCount" }
        val modifiers = ArrayList<AttributeModifier>(modifierCount)
        repeat(modifierCount) {
            val id = reader.readString()
            val amount = reader.readDouble()
            val operation = reader.readUnsignedByte()
            modifiers += AttributeModifier(id, amount, operation)
        }
        values += AttributeValue(attributeId, base, modifiers)
    }
    return AttributesUpdate(entityId, values)
}

/**
 * `set_player_team` (0x6F): имя команды, метод (0 добавить, 1 удалить, 2 изменить,
 * 3 добавить игроков, 4 убрать игроков), параметры для 0/2 и список игроков для 0/3/4.
 */
data class TeamPacket(
    val name: String,
    val method: Int,
    val players: List<String>,
    val color: Int?,
    val options: Int,
    val nameTagVisibility: String?,
    val collisionRule: String?,
)

fun readTeamPacket(body: ByteArray): TeamPacket {
    val reader = ByteReader(body)
    val name = reader.readString()
    val method = reader.readUnsignedByte()
    var color: Int? = null
    var options = 0
    var visibility: String? = null
    var collision: String? = null
    if (method == 0 || method == 2) {
        // displayName, prefix и suffix — компоненты NBT; содержимое не нужно, только длина.
        repeat(3) { mcplus.protocol.nbt.NbtReader.read(reader) }
        visibility = reader.readString()
        collision = reader.readString()
        if (reader.readBoolean()) color = reader.readVarInt()
        options = reader.readUnsignedByte()
    }
    val players = ArrayList<String>()
    if (method == 0 || method == 3 || method == 4) {
        val count = reader.readVarInt()
        require(count in 0..4096) { "Игроков в команде: $count" }
        repeat(count) { players += reader.readString(64) }
    }
    return TeamPacket(name, method, players, color, options, visibility, collision)
}
