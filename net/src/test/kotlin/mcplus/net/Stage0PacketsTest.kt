package mcplus.net

import mcplus.protocol.ByteReader
import mcplus.protocol.ByteWriter
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Разбор пакетов этапа 0: телепорт, пачка блоков, выгрузка чанка, импульс, взмах,
 * принудительный взгляд и полный `respawn`.
 *
 * Тела собраны по раскладкам из `javap` серверных классов 26.3, а не по памяти: у
 * `teleport_entity` набор `Relative` — фиксированный int, у `entity_position_sync` —
 * `PositionPath` с типом, у `section_blocks_update` — long секции и VarLong на блок.
 */
class Stage0PacketsTest {

    @Test
    fun `teleport entity reads position velocity and relatives`() {
        val body = ByteWriter()
            .writeVarInt(77)
            .writeDouble(10.5).writeDouble(64.0).writeDouble(-3.25)
            .writeDouble(0.1).writeDouble(-0.2).writeDouble(0.3)
            .writeFloat(90f).writeFloat(-15f)
            .writeInt(RelativeBits.Y)
            .writeBoolean(true)
            .toByteArray()

        val teleport = readTeleportEntity(body)
        assertEquals(77, teleport.id)
        assertEquals(10.5, teleport.x)
        assertEquals(64.0, teleport.y)
        assertEquals(-3.25, teleport.z)
        assertEquals(0.1, teleport.velocityX)
        assertEquals(-0.2, teleport.velocityY)
        assertEquals(0.3, teleport.velocityZ)
        assertEquals(90f, teleport.yaw)
        assertEquals(-15f, teleport.pitch)
        assertEquals(RelativeBits.Y, teleport.relatives)
        assertTrue(teleport.onGround)
    }

    @Test
    fun `position sync reads linear path`() {
        val body = ByteWriter()
            .writeVarInt(5)
            .writeVarInt(0)
            .writeDouble(1.0).writeDouble(2.0).writeDouble(3.0)
            .writeFloat(45f).writeFloat(10f)
            .writeBoolean(false)
            .toByteArray()

        val sync = readEntityPositionSync(body)
        assertEquals(5, sync.id)
        assertEquals(1.0, sync.x)
        assertEquals(2.0, sync.y)
        assertEquals(3.0, sync.z)
        assertEquals(45f, sync.yaw)
        assertEquals(10f, sync.pitch)
        assertTrue(!sync.onGround)
        assertTrue(!sync.stepped)
    }

    @Test
    fun `position sync takes the last point of a stepped path`() {
        val body = ByteWriter()
            .writeVarInt(9)
            .writeVarInt(1)
            .writeVarInt(2)
            .writeDouble(0.0).writeDouble(0.0).writeDouble(0.0).writeVarInt(1)
            .writeDouble(7.0).writeDouble(8.0).writeDouble(9.0).writeVarInt(2)
            .writeFloat(0f).writeFloat(0f)
            .writeBoolean(true)
            .toByteArray()

        val sync = readEntityPositionSync(body)
        assertEquals(7.0, sync.x)
        assertEquals(8.0, sync.y)
        assertEquals(9.0, sync.z)
        assertTrue(sync.stepped)
        assertTrue(sync.onGround)
    }

    @Test
    fun `section blocks update decodes section and block coordinates`() {
        val sectionX = 2
        val sectionY = -1
        val sectionZ = -3
        val packed = sectionLong(sectionX, sectionY, sectionZ)
        val localX = 5
        val localY = 6
        val localZ = 7
        val local = (localY shl 8) or (localZ shl 4) or localX
        val state = 1234
        val entry = (state.toLong() shl 12) or local.toLong()

        val body = ByteWriter()
            .writeLong(packed)
            .writeVarInt(1)
            .writeVarLong(entry)
            .toByteArray()

        val update = readSectionBlocksUpdate(body)
        assertEquals(sectionX, update.sectionX)
        assertEquals(sectionY, update.sectionY)
        assertEquals(sectionZ, update.sectionZ)
        assertEquals(1, update.changes.size)
        val change = update.changes[0]
        assertEquals(sectionX * 16 + localX, change.x)
        assertEquals(sectionY * 16 + localY, change.y)
        assertEquals(sectionZ * 16 + localZ, change.z)
        assertEquals(state, change.state)
    }

    @Test
    fun `transient block reads position and state`() {
        val body = ByteWriter()
            .writePosition(10, 64, -5)
            .writeVarInt(1234)
            .toByteArray()
        val block = readAddTransientBlock(body)
        assertEquals(10, block.x)
        assertEquals(64, block.y)
        assertEquals(-5, block.z)
        assertEquals(1234, block.state)
    }

    @Test
    fun `forget chunk reads both coordinates`() {
        val packed = (0x00000005L) or (0xFFFFFFFEL shl 32)
        val body = ByteWriter().writeLong(packed).toByteArray()
        val chunk = readForgetLevelChunk(body)
        assertEquals(5, chunk.x)
        assertEquals(-2, chunk.z)
    }

    @Test
    fun `entity motion divides shorts by 8000`() {
        val body = ByteWriter()
            .writeVarInt(12)
            .writeShort(4000)
            .writeShort(-8000)
            .writeShort(0)
            .toByteArray()
        val motion = readEntityMotion(body)
        assertEquals(12, motion.id)
        assertEquals(0.5, motion.velocityX)
        assertEquals(-1.0, motion.velocityY)
        assertEquals(0.0, motion.velocityZ)
    }

    @Test
    fun `swing animation reads hand type and duration`() {
        val body = ByteWriter()
            .writeVarInt(3)
            .writeVarInt(1)
            .writeVarInt(2)
            .writeVarInt(8)
            .toByteArray()
        val swing = readSwingAnimation(body)
        assertEquals(3, swing.id)
        assertEquals(1, swing.hand)
        assertEquals(2, swing.type)
        assertEquals(8, swing.duration)
    }

    @Test
    fun `player look at reads a point`() {
        val body = ByteWriter()
            .writeVarInt(1)
            .writeDouble(100.0).writeDouble(70.0).writeDouble(-20.0)
            .writeBoolean(false)
            .toByteArray()
        val look = readPlayerLookAt(body)
        assertEquals(1, look.fromAnchor)
        assertEquals(100.0, look.x)
        assertEquals(70.0, look.y)
        assertEquals(-20.0, look.z)
        assertTrue(!look.atEntity)
    }

    @Test
    fun `player look at reads an entity target`() {
        val body = ByteWriter()
            .writeVarInt(0)
            .writeDouble(0.0).writeDouble(0.0).writeDouble(0.0)
            .writeBoolean(true)
            .writeVarInt(42)
            .writeVarInt(1)
            .toByteArray()
        val look = readPlayerLookAt(body)
        assertTrue(look.atEntity)
        assertEquals(42, look.entityId)
        assertEquals(1, look.toAnchor)
    }

    @Test
    fun `player rotation reads angles and relative flags`() {
        val body = ByteWriter()
            .writeFloat(30f).writeBoolean(true)
            .writeFloat(-10f).writeBoolean(false)
            .toByteArray()
        val rotation = readPlayerRotation(body)
        assertEquals(30f, rotation.yaw)
        assertTrue(rotation.relativeYaw)
        assertEquals(-10f, rotation.pitch)
        assertTrue(!rotation.relativePitch)
    }

    @Test
    fun `respawn reads the whole spawn info`() {
        val body = ByteWriter()
            .writeVarInt(3)
            .writeString("minecraft:the_nether")
            .writeLong(0x1234L)
            .writeVarInt(1)
            .writeVarInt(0)
            .writeBoolean(false)
            .writeBoolean(true)
            .writeBoolean(true)
            .writeString("minecraft:overworld")
            .writePosition(10, 64, -5)
            .writeVarInt(7)
            .writeVarInt(63)
            .writeByte(3)
            .toByteArray()

        val info = readSpawnInfo(ByteReader(body))
        assertEquals(3, info.dimensionTypeId)
        assertEquals("minecraft:the_nether", info.dimensionName)
        assertEquals(0x1234L, info.hashedSeed)
        assertEquals(1, info.gameType)
        assertNull(info.previousGameType)
        assertTrue(!info.debugWorld)
        assertTrue(info.flatWorld)
        assertEquals("minecraft:overworld", info.deathDimension)
        assertEquals(10, info.deathX)
        assertEquals(64, info.deathY)
        assertEquals(-5, info.deathZ)
        assertEquals(7, info.portalCooldown)
        assertEquals(63, info.seaLevel)
        assertEquals(3, info.dataToKeep)
    }

    @Test
    fun `motion moves the target before the next position packet`() {
        val entity = TrackedEntity(1, UUID.randomUUID(), 1)
        entity.place(0.0, 0.0, 0.0)
        entity.applyMotion(1.0, 0.0, 0.0)
        entity.interpolate(1.0)
        assertEquals(2.0, entity.x, 0.001)
    }

    @Test
    fun `tracker applies teleport motion and swing packets`() {
        val tracker = EntityTracker()
        val spawn = mcplus.protocol.Packet(
            mcplus.net.proto.Protocol777.Play.SPAWN_ENTITY,
            ByteWriter()
                .writeVarInt(50)
                .writeUuid(UUID.randomUUID())
                .writeVarInt(1)
                .writeDouble(0.0).writeDouble(0.0).writeDouble(0.0)
                .writeByte(0).writeByte(0)
                .toByteArray(),
        )
        tracker.onPacket(spawn)
        assertNotNull(tracker.byId(50))

        val teleport = mcplus.protocol.Packet(
            mcplus.net.proto.Protocol777.Play.TELEPORT_ENTITY,
            ByteWriter()
                .writeVarInt(50)
                .writeDouble(20.0).writeDouble(64.0).writeDouble(-8.0)
                .writeDouble(0.0).writeDouble(0.0).writeDouble(0.0)
                .writeFloat(180f).writeFloat(0f)
                .writeInt(0)
                .writeBoolean(true)
                .toByteArray(),
        )
        tracker.onPacket(teleport)
        tracker.tick(1.0)
        assertEquals(20.0, tracker.byId(50)!!.x)

        val motion = mcplus.protocol.Packet(
            mcplus.net.proto.Protocol777.Play.SET_ENTITY_MOTION,
            ByteWriter().writeVarInt(50).writeShort(8000).writeShort(0).writeShort(0).toByteArray(),
        )
        tracker.onPacket(motion)
        assertEquals(1, tracker.motionPackets)
        assertEquals(Triple(1.0, 0.0, 0.0), tracker.byId(50)!!.lastMotion)

        val swing = mcplus.protocol.Packet(
            mcplus.net.proto.Protocol777.Play.SWING_ANIMATION,
            ByteWriter().writeVarInt(50).writeVarInt(0).writeVarInt(1).writeVarInt(8).toByteArray(),
        )
        tracker.onPacket(swing)
        assertTrue(tracker.byId(50)!!.swingProgress(System.nanoTime() + 100_000_000L) in 0f..1f)
    }

    private fun sectionLong(x: Int, y: Int, z: Int): Long =
        ((x.toLong() and 0x3FFFFF) shl 42) or
            ((z.toLong() and 0x3FFFFF) shl 20) or
            (y.toLong() and 0xFFFFF)
}

