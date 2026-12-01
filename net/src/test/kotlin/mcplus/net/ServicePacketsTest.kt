package mcplus.net

import mcplus.protocol.ByteWriter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Служебные пакеты: каналы, бой, задержка и cookie. */
class ServicePacketsTest {

    @Test
    fun `custom payload keeps channel and bytes`() {
        val payloadBytes = byteArrayOf(5, 1, 2, 3)
        val body = ByteWriter()
            .writeString("minecraft:brand")
            .writeBytes(payloadBytes)
            .toByteArray()
        val payload = readCustomPayload(body)
        assertEquals("minecraft:brand", payload.channel)
        assertTrue(payload.data.contentEquals(payloadBytes))
    }

    @Test
    fun `combat end reads duration`() {
        assertEquals(42, readCombatEnd(ByteWriter().writeVarInt(42).toByteArray()))
    }

    @Test
    fun `combat kill reads player and message`() {
        val message = "Bank was slain by Zombie"
        val body = ByteWriter()
            .writeVarInt(7)
            .writeByte(8)                     // NBT string
            .writeShort(message.length)
            .writeBytes(message.toByteArray(Charsets.UTF_8))
            .toByteArray()
        val kill = readCombatKill(body)
        assertEquals(7, kill.playerId)
        assertEquals(message, kill.message)
    }

    @Test
    fun `ping is an int`() {
        assertEquals(1234, readPing(ByteWriter().writeInt(1234).toByteArray()))
    }

    @Test
    fun `stop sound reads source and name`() {
        val body = ByteWriter()
            .writeByte(3)
            .writeVarInt(4)
            .writeString("block.stone.break")
            .toByteArray()
        val stop = readStopSound(body)
        assertEquals(4, stop.source)
        assertEquals("block.stone.break", stop.name)
    }

    @Test
    fun `stop sound can have neither field`() {
        val stop = readStopSound(ByteWriter().writeByte(0).toByteArray())
        assertEquals(null, stop.source)
        assertEquals(null, stop.name)
    }

    @Test
    fun `server data reads motd without icon`() {
        val motd = "Test server"
        val body = ByteWriter()
            .writeByte(8).writeShort(motd.length).writeBytes(motd.toByteArray(Charsets.UTF_8))
            .writeBoolean(false)
            .toByteArray()
        val data = readServerData(body)
        assertEquals(motd, data.motd)
        assertEquals(0, data.iconBytes)
    }

    @Test
    fun `cookie request and store`() {
        val request = ByteWriter().writeString("minecraft:server_id").toByteArray()
        assertEquals("minecraft:server_id", readCookieRequest(request))

        val stored = ByteWriter()
            .writeString("minecraft:server_id")
            .writeBytes(byteArrayOf(1, 2, 3))
            .toByteArray()
        val cookie = readStoreCookie(stored)
        assertEquals("minecraft:server_id", cookie.id)
        assertTrue(cookie.payload.contentEquals(byteArrayOf(1, 2, 3)))
    }
}

