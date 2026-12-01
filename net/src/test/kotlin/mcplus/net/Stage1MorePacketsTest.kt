package mcplus.net

import mcplus.protocol.ByteReader
import mcplus.protocol.ByteWriter
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Пакеты раунда 131: ссылки, метки, камера, биомы, чат. */
class Stage1MorePacketsTest {

    @Test
    fun `server links read known type and custom name`() {
        val body = ByteWriter()
            .writeVarInt(2)
            // Известный тип: 0 — report_bug.
            .writeBoolean(true).writeVarInt(0).writeString("https://example.org/bug")
            // Своё название: компонент-NBT и адрес.
            .writeBoolean(false).writeByte(8).writeShort(4)
            .writeBytes("Help".toByteArray(Charsets.UTF_8))
            .writeString("https://example.org/help")
            .toByteArray()
        val links = readServerLinks(body)
        assertEquals(2, links.size)
        assertEquals("report_bug", links[0].knownType)
        assertEquals("https://example.org/bug", links[0].url)
        assertNull(links[1].knownType)
        assertEquals("Help", links[1].label)
        assertEquals("https://example.org/help", links[1].url)
    }

    @Test
    fun `report details read pairs`() {
        val body = ByteWriter()
            .writeVarInt(2)
            .writeString("server").writeString("test")
            .writeString("version").writeString("26.3")
            .toByteArray()
        assertEquals(mapOf("server" to "test", "version" to "26.3"), readCustomReportDetails(body))
    }

    @Test
    fun `waypoint vec3i keeps coordinates`() {
        val uuid = UUID.randomUUID()
        val body = ByteWriter()
            .writeVarInt(WaypointOperation.TRACK)
            .writeBoolean(true).writeUuid(uuid)
            .writeString("minecraft:default")
            .writeBoolean(true).writeInt(0xFF0000)
            .writeVarInt(WaypointType.VEC3I)
            .writeVarInt(10).writeVarInt(70).writeVarInt(-20)
            .toByteArray()
        val update = readWaypoint(body)
        assertEquals(uuid.toString(), update.id)
        assertEquals(10.0, update.x)
        assertEquals(70.0, update.y)
        assertEquals(-20.0, update.z)
        assertEquals(0xFF0000, update.color)
    }

    @Test
    fun `waypoint chunk uses chunk centre`() {
        val body = ByteWriter()
            .writeVarInt(WaypointOperation.UPDATE)
            .writeBoolean(false).writeString("base")
            .writeString("minecraft:default").writeBoolean(false)
            .writeVarInt(WaypointType.CHUNK)
            .writeVarInt(3).writeVarInt(-2)
            .toByteArray()
        val update = readWaypoint(body)
        assertEquals("base", update.id)
        assertEquals(3 * 16.0 + 8, update.x)
        assertEquals(-2 * 16.0 + 8, update.z)
        assertNull(update.y)
    }

    @Test
    fun `waypoint azimuth keeps angle`() {
        val body = ByteWriter()
            .writeVarInt(WaypointOperation.TRACK)
            .writeBoolean(true).writeUuid(UUID.randomUUID())
            .writeString("minecraft:default").writeBoolean(false)
            .writeVarInt(WaypointType.AZIMUTH)
            .writeFloat(1.5f)
            .toByteArray()
        assertEquals(1.5f, readWaypoint(body).azimuth)
    }

    @Test
    fun `waypoints track update and untrack`() {
        val state = Waypoints()
        val track = WaypointUpdate(
            WaypointOperation.TRACK, "a", null, "a", "s", null, WaypointType.VEC3I, 1.0, 2.0, 3.0, null,
        )
        assertTrue(state.apply(track))
        assertEquals(1, state.size)
        val update = track.copy(operation = WaypointOperation.UPDATE, x = 5.0)
        assertTrue(state.apply(update))
        assertEquals(5.0, state.snapshot().single().x)
        val unknown = track.copy(id = "b", operation = WaypointOperation.UPDATE)
        assertFalse(state.apply(unknown))
        assertTrue(state.apply(track.copy(operation = WaypointOperation.UNTRACK)))
        assertEquals(0, state.size)
    }

    @Test
    fun `camera and world extras read their bodies`() {
        assertEquals(17, readSetCamera(ByteWriter().writeVarInt(17).toByteArray()))
        assertEquals(8, readSimulationDistance(ByteWriter().writeVarInt(8).toByteArray()))
        val power = readProjectilePower(ByteWriter().writeVarInt(5).writeDouble(0.5).toByteArray())
        assertEquals(5, power.entityId)
        assertEquals(0.5, power.acceleration)
    }

    @Test
    fun `ping request and response are long`() {
        val time = 1_234_567_890_123L
        val body = pingRequestBody(time)
        assertEquals(8, body.size)
        assertEquals(time, readPongResponse(body))
    }

    @Test
    fun `default spawn keeps dimension position and angles`() {
        val body = ByteWriter()
            .writeString("minecraft:overworld")
            .writePosition(10, 64, -20)
            .writeFloat(90f).writeFloat(-10f)
            .toByteArray()
        val spawn = readDefaultSpawn(body)
        assertEquals("minecraft:overworld", spawn.dimension)
        assertEquals(10, spawn.x)
        assertEquals(64, spawn.y)
        assertEquals(-20, spawn.z)
        assertEquals(90f, spawn.yaw)
        assertEquals(-10f, spawn.pitch)
    }

    @Test
    fun `disguised chat reads name and message`() {
        val body = ByteWriter()
            .writeByte(8).writeShort(5).writeBytes("Hello".toByteArray(Charsets.UTF_8))
            .writeVarInt(1)
            .writeByte(8).writeShort(4).writeBytes("Nick".toByteArray(Charsets.UTF_8))
            .writeBoolean(false)
            .toByteArray()
        val chat = readDisguisedChat(body)
        assertEquals("Nick", chat.name)
        assertEquals("Hello", chat.message.text)
    }

    @Test
    fun `delete chat reads signature id and full signature`() {
        val byId = readDeleteChat(ByteWriter().writeVarInt(8).toByteArray())
        assertEquals(7, byId.signatureId)
        assertNull(byId.signatureHex)

        val full = ByteArray(256) { it.toByte() }
        val body = ByteWriter()
            .writeVarInt(0)
            .writeBytes(full)
            .toByteArray()
        val deleted = readDeleteChat(body)
        assertNull(deleted.signatureId)
        assertEquals(512, deleted.signatureHex?.length)
    }

    @Test
    fun `chat log removes line by signature`() {
        val chat = ChatLog()
        chat.add(StyledText.plain("first"), signatureId = 0)
        chat.add(StyledText.plain("second"), signatureId = 1, signatureHex = "ab")
        assertTrue(chat.remove(1, null))
        assertEquals(listOf("first"), chat.snapshot().map { it.text })
        assertTrue(chat.remove(null, "ab") == false)
        chat.add(StyledText.plain("third"), signatureHex = "cd")
        assertTrue(chat.remove(null, "cd"))
    }

    @Test
    fun `biome update reads chunk and sections`() {
        val data = ByteWriter()
            .writeByte(0).writeVarInt(5)          // одна палитра, id 5
            .writeByte(0).writeVarInt(7)
            .toByteArray()
        val packed = (4L shl 32) or (-3L and 0xFFFF_FFFFL)
        val body = ByteWriter()
            .writeVarInt(1)
            .writeLong(packed)
            .writeByteArray(data)
            .toByteArray()
        val updates = readBiomeUpdates(body)
        assertEquals(1, updates.size)
        val update = updates.single()
        assertEquals(4, update.chunkX)
        assertEquals(-3, update.chunkZ)
        val sections = parseBiomeSections(update.data, 2)
        assertEquals(2, sections.size)
        assertTrue(sections[0].all { it == 5 })
        assertTrue(sections[1].all { it == 7 })
    }

    @Test
    fun `player info listed flag and display name`() {
        val uuid = UUID.randomUUID()
        val body = ByteWriter()
            .writeByte(0x01 or 0x08 or 0x10 or 0x20) // add, listed, latency, display name
            .writeVarInt(1)
            .writeUuid(uuid)
            .writeString("Alice")
            .writeVarInt(0)                        // properties
            .writeBoolean(true)                    // listed
            .writeVarInt(42)                       // latency
            .writeBoolean(true)
            .writeByte(8)
            .writeShort("Алиса".toByteArray(Charsets.UTF_8).size)
            .writeBytes("Алиса".toByteArray(Charsets.UTF_8))
            .toByteArray()
        val players = PlayerList()
        assertTrue(players.onPacket(mcplus.net.proto.Protocol777.Play.PLAYER_INFO, body))
        assertEquals(listOf("Алиса" to 42), players.namesWithLatency())
        assertEquals("Alice", players.nameOf(uuid))
    }

    @Test
    fun `player info can hide a player from tab`() {
        val uuid = UUID.randomUUID()
        val add = ByteWriter()
            .writeByte(0x01)
            .writeVarInt(1)
            .writeUuid(uuid)
            .writeString("Bob")
            .writeVarInt(0)
            .toByteArray()
        val players = PlayerList()
        players.onPacket(mcplus.net.proto.Protocol777.Play.PLAYER_INFO, add)
        assertEquals(1, players.names().size)

        val hide = ByteWriter()
            .writeByte(0x08)                       // только listed
            .writeVarInt(1)
            .writeUuid(uuid)
            .writeBoolean(false)
            .toByteArray()
        players.onPacket(mcplus.net.proto.Protocol777.Play.PLAYER_INFO, hide)
        assertTrue(players.names().isEmpty())
    }

    @Test
    fun `vehicle move reads position and angles`() {
        val body = ByteWriter()
            .writeDouble(10.5).writeDouble(64.0).writeDouble(-3.25)
            .writeFloat(90f).writeFloat(-15f)
            .toByteArray()
        val move = readVehicleMove(body)
        assertEquals(10.5, move.x)
        assertEquals(64.0, move.y)
        assertEquals(-3.25, move.z)
        assertEquals(90f, move.yaw)
        assertEquals(-15f, move.pitch)
    }

    @Test
    fun `open book reads the hand`() {
        assertEquals(0, readOpenBook(ByteWriter().writeVarInt(0).toByteArray()))
        assertEquals(1, readOpenBook(ByteWriter().writeVarInt(1).toByteArray()))
    }

    @Test
    fun `resource pack push reads url hash and prompt`() {
        val id = java.util.UUID.fromString("00000000-0000-0000-0000-0000000000aa")
        val body = ByteWriter()
            .writeUuid(id)
            .writeString("https://example.org/pack.zip")
            .writeString("0123456789abcdef")
            .writeBoolean(true)
            .writeBoolean(true)
            .writeByte(8)
            .writeShort("pack".toByteArray(Charsets.UTF_8).size)
            .writeBytes("pack".toByteArray(Charsets.UTF_8))
            .toByteArray()
        val pack = readResourcePackPush(body)
        assertEquals(id, pack.id)
        assertEquals("https://example.org/pack.zip", pack.url)
        assertEquals("0123456789abcdef", pack.hash)
        assertTrue(pack.required)
        assertEquals("pack", pack.prompt)
    }

    @Test
    fun `resource pack pop can remove one or all`() {
        val id = java.util.UUID.randomUUID()
        val one = ByteWriter().writeBoolean(true).writeUuid(id).toByteArray()
        assertEquals(id, readResourcePackPop(one))
        assertEquals(null, readResourcePackPop(ByteWriter().writeBoolean(false).toByteArray()))
    }

    @Test
    fun `decline body is uuid and action`() {
        val id = java.util.UUID.randomUUID()
        val reader = ByteReader(resourcePackDeclineBody(id))
        assertEquals(id, reader.readUuid())
        assertEquals(1, reader.readVarInt())
        assertEquals(0, reader.remaining)
    }

    @Test
    fun `mount screen reads container columns and entity`() {
        val body = ByteWriter().writeVarInt(7).writeVarInt(3).writeVarInt(42).toByteArray()
        val screen = readMountScreen(body)
        assertEquals(7, screen.containerId)
        assertEquals(3, screen.columns)
        assertEquals(42, screen.entityId)
    }

    @Test
    fun `sign editor reads position and side`() {
        val body = ByteWriter().writePosition(10, 64, -20).writeBoolean(true).toByteArray()
        val editor = readOpenSignEditor(body)
        assertEquals(10, editor.x)
        assertEquals(64, editor.y)
        assertEquals(-20, editor.z)
        assertTrue(editor.front)
    }

    @Test
    fun `chunk cache center reads x and z`() {
        val body = ByteWriter().writeVarInt(-4).writeVarInt(17).toByteArray()
        assertEquals(-4 to 17, readChunkCacheCenter(body))
    }

    @Test
    fun `transfer reads host and port`() {
        val body = ByteWriter().writeString("play.example.org").writeVarInt(25565).toByteArray()
        val target = readTransferTarget(body)
        assertEquals("play.example.org", target.host)
        assertEquals(25565, target.port)
    }

    @Test
    fun `seen advancements opens a tab or closes the screen`() {
        val opened = ByteReader(seenAdvancementsBody("minecraft:story/root"))
        assertEquals(0, opened.readVarInt())
        assertEquals("minecraft:story/root", opened.readString())
        assertEquals(0, opened.remaining)

        val closed = ByteReader(seenAdvancementsBody(null))
        assertEquals(1, closed.readVarInt())
        assertEquals(0, closed.remaining)
    }
}

