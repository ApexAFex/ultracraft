package mcplus.net

import mcplus.protocol.ByteWriter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Разбор пакетов этапа 1: подтверждение блока, перезарядка, сложность, правила, урон,
 *  атрибуты и команды. Тела собраны по раскладкам из `javap` серверных классов 26.3. */
class Stage1PacketsTest {

    @Test
    fun `block ack reads sequence`() {
        assertEquals(17, readBlockChangedAck(ByteWriter().writeVarInt(17).toByteArray()))
    }

    @Test
    fun `cooldown reads group and ticks`() {
        val body = ByteWriter()
            .writeString("minecraft:ender_pearl")
            .writeVarInt(20)
            .toByteArray()
        val cooldown = readCooldown(body)
        assertEquals("minecraft:ender_pearl", cooldown.group)
        assertEquals(20, cooldown.durationTicks)
    }

    @Test
    fun `difficulty reads value and lock`() {
        val body = ByteWriter().writeVarInt(3).writeBoolean(true).toByteArray()
        val difficulty = readDifficultyChange(body)
        assertEquals(3, difficulty.difficulty)
        assertTrue(difficulty.locked)
    }

    @Test
    fun `game rules read a map`() {
        val body = ByteWriter()
            .writeVarInt(2)
            .writeString("minecraft:doDaylightCycle").writeString("false")
            .writeString("minecraft:keepInventory").writeString("true")
            .toByteArray()
        val rules = readGameRuleValues(body)
        assertEquals(2, rules.size)
        assertEquals("false", rules["minecraft:doDaylightCycle"])
        assertEquals("true", rules["minecraft:keepInventory"])
    }

    @Test
    fun `damage event reads optional ids and position`() {
        val body = ByteWriter()
            .writeVarInt(42)
            .writeVarInt(7)
            .writeVarInt(0)      // косвенного источника нет
            .writeVarInt(6)      // прямой источник: id 5 (VarInt «id + 1»)
            .writeBoolean(true)
            .writeDouble(1.0).writeDouble(2.0).writeDouble(3.0)
            .toByteArray()
        val damage = readDamageEvent(body)
        assertEquals(42, damage.entityId)
        assertEquals(7, damage.damageTypeId)
        assertEquals(-1, damage.causeId)
        assertEquals(5, damage.directId)
        assertTrue(damage.hasPosition)
        assertEquals(1.0, damage.x)
        assertEquals(2.0, damage.y)
        assertEquals(3.0, damage.z)
    }

    @Test
    fun `damage event without position`() {
        val body = ByteWriter()
            .writeVarInt(1).writeVarInt(2).writeVarInt(0).writeVarInt(0).writeBoolean(false)
            .toByteArray()
        val damage = readDamageEvent(body)
        assertTrue(!damage.hasPosition)
        assertEquals(0.0, damage.x)
    }

    @Test
    fun `attributes read base and modifiers`() {
        val body = ByteWriter()
            .writeVarInt(9)
            .writeVarInt(1)
            .writeVarInt(26)                 // movement_speed
            .writeDouble(0.1)
            .writeVarInt(1)
            .writeString("minecraft:test").writeDouble(0.02).writeByte(0)
            .toByteArray()
        val update = readAttributesUpdate(body)
        assertEquals(9, update.entityId)
        assertEquals(1, update.values.size)
        val value = update.values[0]
        assertEquals(26, value.attributeId)
        assertEquals(0.1, value.base)
        assertEquals(1, value.modifiers.size)
        assertEquals("minecraft:test", value.modifiers[0].id)
        assertEquals(0.02, value.modifiers[0].amount)
        assertEquals(0, value.modifiers[0].operation)
    }

    @Test
    fun `team packet reads color and players`() {
        val body = ByteWriter()
            .writeString("red")
            .writeByte(0)
            // Три пустых компонента NBT: сетевой NBT без имени корня — тип 10 и конец.
            .writeByte(10).writeByte(0)
            .writeByte(10).writeByte(0)
            .writeByte(10).writeByte(0)
            .writeString("always")
            .writeString("always")
            .writeBoolean(true).writeVarInt(12)  // цвет red
            .writeByte(0)
            .writeVarInt(2).writeString("Alpha", 64).writeString("Beta", 64)
            .toByteArray()
        val team = readTeamPacket(body)
        assertEquals("red", team.name)
        assertEquals(0, team.method)
        assertEquals(12, team.color)
        assertEquals("always", team.nameTagVisibility)
        assertEquals(listOf("Alpha", "Beta"), team.players)
    }

    @Test
    fun `team remove has no parameters`() {
        val body = ByteWriter().writeString("blue").writeByte(1).toByteArray()
        val team = readTeamPacket(body)
        assertEquals(1, team.method)
        assertNull(team.color)
        assertTrue(team.players.isEmpty())
    }
}
