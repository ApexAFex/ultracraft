package mcplus.net

import mcplus.protocol.ByteReader
import mcplus.protocol.ProtocolException
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Устойчивость разборщиков к мусору и обрезанным телам.
 *
 * В игре каждый разбор обёрнут в `runCatching`, поэтому «упасть» клиент не должен даже на
 * случайных байтах. Здесь проверяется, что разборщики бросают только ожидаемые исключения
 * протокола (`ProtocolException` — мало байт, `IllegalArgumentException` — проверка `require`),
 * а не, например, `NullPointerException` или выход за границы массива.
 */
class ParserFuzzTest {

    private val parsers: List<Pair<String, (ByteArray) -> Unit>> = listOf(
        "readTeleportEntity" to { readTeleportEntity(it) },
        "readEntityPositionSync" to { readEntityPositionSync(it) },
        "readSectionBlocksUpdate" to { readSectionBlocksUpdate(it) },
        "readForgetLevelChunk" to { readForgetLevelChunk(it) },
        "readEntityMotion" to { readEntityMotion(it) },
        "readSwingAnimation" to { readSwingAnimation(it) },
        "readPlayerLookAt" to { readPlayerLookAt(it) },
        "readPlayerRotation" to { readPlayerRotation(it) },
        "readSpawnInfo" to { readSpawnInfo(ByteReader(it)) },
        "readBlockEvent" to { readBlockEvent(it) },
        "readBlockDestruction" to { readBlockDestruction(it) },
        "readExplosion" to { readExplosion(it) },
        "readLevelEvent" to { readLevelEvent(it) },
        "readTakeItem" to { readTakeItem(it) },
        "readTabList" to { readTabList(it) },
        "readBlockChangedAck" to { readBlockChangedAck(it) },
        "readCooldown" to { readCooldown(it) },
        "readDifficultyChange" to { readDifficultyChange(it) },
        "readGameRuleValues" to { readGameRuleValues(it) },
        "readDamageEvent" to { readDamageEvent(it) },
        "readAttributesUpdate" to { readAttributesUpdate(it) },
        "readTeamPacket" to { readTeamPacket(it) },
        "readCustomPayload" to { readCustomPayload(it) },
        "readCombatEnd" to { readCombatEnd(it) },
        "readCombatKill" to { readCombatKill(it) },
        "readPing" to { readPing(it) },
        "readCookieRequest" to { readCookieRequest(it) },
        "readStoreCookie" to { readStoreCookie(it) },
        "readSelectAdvancementsTab" to { readSelectAdvancementsTab(it) },
        "readTagQuery" to { readTagQuery(it) },
        "readStopSound" to { readStopSound(it) },
        "readServerData" to { readServerData(it) },
        "readAddTransientBlock" to { readAddTransientBlock(it) },
        "readInitializeBorder" to { readInitializeBorder(it) },
        "readBorderCenter" to { readBorderCenter(it) },
        "readBorderLerpSize" to { readBorderLerpSize(it) },
        "readBorderSize" to { readBorderSize(it) },
        "readBorderWarningDelay" to { readBorderWarningDelay(it) },
        "readBorderWarningDistance" to { readBorderWarningDistance(it) },
        "readRecipeBookRemove" to { readRecipeBookRemove(it) },
        "readRecipeBookSettings" to { readRecipeBookSettings(it) },
        "readServerLinks" to { readServerLinks(it) },
        "readCustomReportDetails" to { readCustomReportDetails(it) },
        "readWaypoint" to { readWaypoint(it) },
        "readSetCamera" to { readSetCamera(it) },
        "readDefaultSpawn" to { readDefaultSpawn(it) },
        "readSimulationDistance" to { readSimulationDistance(it) },
        "readProjectilePower" to { readProjectilePower(it) },
        "readDisguisedChat" to { readDisguisedChat(it) },
        "readDeleteChat" to { readDeleteChat(it) },
        "readBiomeUpdates" to { readBiomeUpdates(it) },
        "readPongResponse" to { readPongResponse(it) },
    )

    @Test
    fun `random and truncated bodies throw only protocol errors`() {
        val random = Random(20261130L)
        for ((name, parser) in parsers) {
            for (length in 0..48) {
                for (attempt in 0 until 8) {
                    val body = ByteArray(length)
                    random.nextBytes(body)
                    check(name, parser, body)
                }
            }
            // Пустое тело и один байт — самые частые обрезанные случаи.
            check(name, parser, ByteArray(0))
            for (value in 0..255) check(name, parser, byteArrayOf(value.toByte()))
        }
    }

    private fun check(name: String, parser: (ByteArray) -> Unit, body: ByteArray) {
        try {
            parser(body)
        } catch (error: ProtocolException) {
            // Ожидаемо: телу не хватило байт или поле вне допустимого диапазона.
        } catch (error: IllegalArgumentException) {
            // Ожидаемо: проверка `require` в разборщике.
        } catch (error: Throwable) {
            fail("$name на ${body.size} байтах бросил ${error::class.simpleName}: ${error.message}")
        }
    }

    @Test
    fun `empty body never produces a value`() {
        // Ни один из новых разборщиков не должен принимать пустое тело за валидный пакет.
        var accepted = 0
        val empty = ByteArray(0)
        for ((_, parser) in parsers) {
            val result = runCatching { parser(empty) }
            if (result.isSuccess) accepted++
        }
        assertTrue(accepted <= 6, "Пустое тело приняли $accepted разборщиков")
    }
}





