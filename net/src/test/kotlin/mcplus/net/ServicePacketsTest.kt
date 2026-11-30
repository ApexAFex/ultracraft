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

