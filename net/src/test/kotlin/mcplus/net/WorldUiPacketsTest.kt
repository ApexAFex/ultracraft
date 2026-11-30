package mcplus.net

import mcplus.protocol.ByteWriter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Граница мира и книга рецептов: разбор пакетов 1-05 и 1-19. */
class WorldUiPacketsTest {

    @Test
    fun `initialize border reads all fields`() {
        val body = ByteWriter()
            .writeDouble(10.0).writeDouble(-5.0)
            .writeDouble(100.0).writeDouble(50.0)
            .writeVarLong(40L)
            .writeVarInt(29_999_984)
            .writeVarInt(5).writeVarInt(15)
            .toByteArray()
        val border = readInitializeBorder(body)
        assertEquals(10.0, border.centerX)
        assertEquals(-5.0, border.centerZ)
        assertEquals(50.0, border.size)
        assertEquals(40L, border.lerpTicks)
        assertEquals(29_999_984, border.maxSize)
        assertEquals(5, border.warningBlocks)
        assertEquals(15, border.warningTime)
    }

    @Test
    fun `border updates change one field`() {
        assertEquals(3.0 to -2.0, readBorderCenter(ByteWriter().writeDouble(3.0).writeDouble(-2.0).toByteArray()))
        val lerp = readBorderLerpSize(
            ByteWriter().writeDouble(100.0).writeDouble(20.0).writeVarLong(200L).toByteArray(),
        )
        assertEquals(20.0, lerp.second)
        assertEquals(200L, lerp.third)
        assertEquals(7.5, readBorderSize(ByteWriter().writeDouble(7.5).toByteArray()))
        assertEquals(3, readBorderWarningDelay(ByteWriter().writeVarInt(3).toByteArray()))
        assertEquals(9, readBorderWarningDistance(ByteWriter().writeVarInt(9).toByteArray()))
    }

    @Test
    fun `select advancements tab reads identifier`() {
        val body = ByteWriter().writeString("minecraft:story/root").toByteArray()
        assertEquals("minecraft:story/root", readSelectAdvancementsTab(body))
    }

    @Test
    fun `tag query reads transaction and nbt`() {
        val body = ByteWriter()
            .writeVarInt(5)
            .writeByte(10).writeByte(0) // пустой compound без имени корня
            .toByteArray()
        val query = readTagQuery(body)
        assertEquals(5, query.transactionId)
        assertTrue(query.tag is mcplus.protocol.nbt.NbtCompound)
    }

    @Test
    fun `recipe removal reads ids`() {
        val body = ByteWriter().writeVarInt(2).writeVarInt(11).writeVarInt(12).toByteArray()
        assertEquals(listOf(11, 12), readRecipeBookRemove(body))
    }

    @Test
    fun `recipe settings read eight flags`() {
        val body = ByteWriter()
            .writeBoolean(true).writeBoolean(false)
            .writeBoolean(false).writeBoolean(true)
            .writeBoolean(true).writeBoolean(true)
            .writeBoolean(false).writeBoolean(false)
            .toByteArray()
        val settings = readRecipeBookSettings(body)
        assertTrue(settings.craftingOpen)
        assertTrue(!settings.craftingFiltering)
        assertTrue(!settings.furnaceOpen)
        assertTrue(settings.furnaceFiltering)
        assertTrue(settings.blastOpen && settings.blastFiltering)
        assertTrue(!settings.smokerOpen && !settings.smokerFiltering)
    }
}

