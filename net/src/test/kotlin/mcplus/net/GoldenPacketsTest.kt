package mcplus.net

import mcplus.protocol.ByteReader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Золотые тела пакетов: настоящие байты сервера 26.3, снятые флагом `--packet-dump`
 * во время живого прогона (`tools/golden`, 30.11.2026). Тест ловит смену раскладки
 * при обновлении версии: синтетические тела такую ошибку пропускают.
 */
class GoldenPacketsTest {

    private fun body(name: String): ByteArray {
        val stream = javaClass.getResourceAsStream("/golden/$name.hex")
            ?: error("Нет фикстуры $name")
        val text = stream.bufferedReader().readText().trim()
        require(text.length % 2 == 0) { "Нечётная длина hex в $name" }
        return ByteArray(text.length / 2) { index ->
            text.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }

    @Test
    fun `initialize border from the server`() {
        val border = readInitializeBorder(body("init-border"))
        assertTrue(border.size > 0.0)
        assertTrue(border.maxSize > 0)
    }

    @Test
    fun `respawn from the server`() {
        val info = readSpawnInfo(ByteReader(body("respawn")))
        assertTrue(info.dimensionName.isNotBlank())
        assertTrue(info.gameType in 0..3)
    }

    @Test
    fun `combat kill from the server`() {
        val kill = readCombatKill(body("combat-kill"))
        assertTrue(kill.playerId > 0)
        assertTrue(!kill.message.isNullOrBlank())
    }

    @Test
    fun `section blocks update from the server`() {
        val update = readSectionBlocksUpdate(body("section-blocks"))
        assertTrue(update.changes.isNotEmpty())
        assertTrue(update.changes.all { it.state >= 0 })
    }

    @Test
    fun `entity motion from the server`() {
        val motion = readEntityMotion(body("entity-motion"))
        assertTrue(motion.id > 0)
    }

    @Test
    fun `position sync from the server`() {
        val sync = readEntityPositionSync(body("position-sync"))
        assertTrue(sync.id > 0)
    }
}
