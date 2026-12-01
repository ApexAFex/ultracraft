package mcplus.net

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.fail

/**
 * Сверка номеров пакетов с таблицей из серверного jar.
 *
 * Таблица `packets-clientbound.tsv` — это вывод `tools/protocol-ids.java` (регистрация
 * пакетов 26.3). Тест ловит сдвиг номеров при обновлении версии и ошибки вроде той, из-за
 * которой `TELEPORT_ENTITY` указывал на 0x23: там номер был валидным, но **чужим** пакетом,
 * поэтому проверяется ещё и имя.
 *
 * Обновление: `java -cp tools/mcd/server-26.3.jar tools/protocol-ids.java` и заменить файл.
 */
class ProtocolIdsTest {

    @Test
    fun `every clientbound constant points at its own packet`() {
        val table = loadTable()
        assertEquals(144, table.size, "В таблице должно быть 144 клиентских пакета")

        val synonyms = mapOf(
            "SPAWN_ENTITY" to "add_entity",
            "CHUNK_DATA" to "level_chunk_with_light",
            "UPDATE_ENTITY_POSITION" to "move_entity_pos",
            "UPDATE_ENTITY_POSITION_ROTATION" to "move_entity_pos_rot",
            "UPDATE_ENTITY_ROTATION" to "move_entity_rot",
            "TAKE_ITEM" to "take_item_entity",
            "ENTITY_SOUND" to "sound_entity",
            "PLAYER_REMOVE" to "player_info_remove",
            "SYNCHRONIZE_POSITION" to "player_position",
            "MAP_DATA" to "map_item_data",
            "ACKNOWLEDGE_BLOCK_CHANGE" to "block_changed_ack",
            "ABILITIES" to "player_abilities",
            "PLAYER_INFO" to "player_info_update",
            "LOW_DISK_WARNING" to "low_disk_space_warning",
            "DEBUG_BLOCK_VALUE" to "debug/block_value",
            "DEBUG_CHUNK_VALUE" to "debug/chunk_value",
            "DEBUG_ENTITY_VALUE" to "debug/entity_value",
            "DEBUG_EVENT" to "debug/event",
            "DEBUG_SAMPLE" to "debug_sample",
            "GAME_TEST_HIGHLIGHT" to "game_test_highlight_pos",
            "TEST_INSTANCE_BLOCK_STATUS" to "test_instance_block_status",
            "TICKING_STATE" to "ticking_state",
            "TICKING_STEP" to "ticking_step",
        )

        val expected = expectedConstants()
        assertEquals(137, expected.size, "Клиентских констант должно быть 137")
        val seen = HashMap<Int, String>()
        for ((constant, id) in expected) {
            val packet = table[id] ?: fail("$constant: id 0x${id.toString(16)} нет в таблице")
            val wanted = (synonyms[constant] ?: constant).normalize()
            assertEquals(
                wanted,
                packet.normalize(),
                "$constant указывает на 0x${id.toString(16)} = $packet",
            )
            val previous = seen.put(id, constant)
            if (previous != null && previous != constant) {
                fail("$previous и $constant делят id 0x${id.toString(16)}")
            }
        }
    }

    private fun String.normalize(): String = lowercase().replace("_", "")

    private fun loadTable(): Map<Int, String> {
        val stream = javaClass.getResourceAsStream("/packets-clientbound.tsv")
        assertNotNull(stream, "Нет ресурса packets-clientbound.tsv")
        val table = HashMap<Int, String>()
        stream.bufferedReader().forEachLine { line ->
            if (line.isBlank() || line.startsWith("#")) return@forEachLine
            val parts = line.split('\t')
            if (parts.size < 2) return@forEachLine
            val id = parts[0].removePrefix("0x").toIntOrNull(16) ?: return@forEachLine
            table[id] = parts[1]
        }
        return table
    }

    /** Все константы `Protocol777.Play` клиентского направления: имя → номер. */
    private fun expectedConstants(): Map<String, Int> = mapOf(
        "BOSS_EVENT" to 0x09,
        "CHUNK_BATCH_FINISHED" to 0x0B,
        "DISCONNECT" to 0x20,
        "SPAWN_ENTITY" to 0x01,
        "ANIMATE" to 0x02,
        "ENTITY_EVENT" to 0x22,
        "SET_PASSENGERS" to 0x6D,
        "SET_ENTITY_LINK" to 0x66,
        "RECIPE_BOOK_ADD" to 0x4B,
        "REMOVE_ENTITIES" to 0x4E,
        "UPDATE_ENTITY_POSITION" to 0x36,
        "UPDATE_ENTITY_POSITION_ROTATION" to 0x37,
        "UPDATE_ENTITY_ROTATION" to 0x39,
        "LEVEL_EVENT" to 0x2F,
        "EXPLODE" to 0x24,
        "ROTATE_HEAD" to 0x55,
        "ENTITY_POSITION_SYNC" to 0x23,
        "TELEPORT_ENTITY" to 0x80,
        "SECTION_BLOCKS_UPDATE" to 0x56,
        "FORGET_LEVEL_CHUNK" to 0x26,
        "SET_ENTITY_MOTION" to 0x67,
        "SWING_ANIMATION" to 0x7B,
        "PLAYER_LOOK_AT" to 0x48,
        "PLAYER_ROTATION" to 0x4A,
        "CHUNK_DATA" to 0x2E,
        "BLOCK_UPDATE" to 0x08,
        "BLOCK_EVENT" to 0x07,
        "BLOCK_DESTRUCTION" to 0x05,
        "TAB_LIST" to 0x7D,
        "TAKE_ITEM" to 0x7F,
        "LEVEL_PARTICLES" to 0x30,
        "SOUND" to 0x77,
        "ENTITY_SOUND" to 0x76,
        "SET_OBJECTIVE" to 0x6C,
        "SET_SCORE" to 0x70,
        "SET_DISPLAY_OBJECTIVE" to 0x64,
        "RESET_SCORE" to 0x50,
        "SET_ACTION_BAR_TEXT" to 0x59,
        "SET_TITLE_TEXT" to 0x74,
        "SET_SUBTITLE_TEXT" to 0x72,
        "HURT_ANIMATION" to 0x2B,
        "SET_TITLES_ANIMATION" to 0x75,
        "CLEAR_TITLES" to 0x0E,
        "SET_CHUNK_CACHE_RADIUS" to 0x61,
        "BLOCK_ENTITY_DATA" to 0x06,
        "ACKNOWLEDGE_BLOCK_CHANGE" to 0x04,
        "KEEP_ALIVE" to 0x2D,
        "LOGIN" to 0x32,
        "ABILITIES" to 0x41,
        "PLAYER_REMOVE" to 0x46,
        "PLAYER_INFO" to 0x47,
        "SYNCHRONIZE_POSITION" to 0x49,
        "CONTAINER_SET_CONTENT" to 0x12,
        "CONTAINER_SET_SLOT" to 0x14,
        "CONTAINER_SET_DATA" to 0x13,
        "CONTAINER_CLOSE" to 0x11,
        "OPEN_SCREEN" to 0x3C,
        "MAP_DATA" to 0x34,
        "SET_HELD_SLOT" to 0x6B,
        "SET_CURSOR_ITEM" to 0x62,
        "SET_PLAYER_INVENTORY" to 0x6E,
        "SET_HEALTH" to 0x6A,
        "SET_EXPERIENCE" to 0x69,
        "RESPAWN" to 0x54,
        "PLAYER_COMBAT_KILL" to 0x45,
        "GAME_EVENT" to 0x27,
        "SYSTEM_CHAT" to 0x7C,
        "PLAYER_CHAT" to 0x42,
        "SET_TIME" to 0x73,
        "LIGHT_UPDATE" to 0x31,
        "UPDATE_MOB_EFFECT" to 0x87,
        "UPDATE_TAGS" to 0x89,
        "REMOVE_MOB_EFFECT" to 0x4F,
        "SET_ENTITY_DATA" to 0x65,
        "SET_EQUIPMENT" to 0x68,
        "UPDATE_ADVANCEMENTS" to 0x85,
        "AWARD_STATS" to 0x03,
        "MERCHANT_OFFERS" to 0x35,
        "PLACE_GHOST_RECIPE" to 0x40,
        "COOLDOWN" to 0x16,
        "CHANGE_DIFFICULTY" to 0x0A,
        "GAME_RULE_VALUES" to 0x28,
        "DAMAGE_EVENT" to 0x19,
        "UPDATE_ATTRIBUTES" to 0x86,
        "SET_PLAYER_TEAM" to 0x6F,
        "CUSTOM_PAYLOAD" to 0x18,
        "PING" to 0x3E,
        "COOKIE_REQUEST" to 0x15,
        "STORE_COOKIE" to 0x7A,
        "LOW_DISK_WARNING" to 0x33,
        "POST_EFFECTS" to 0x53,
        "CHUNK_BATCH_START" to 0x0C,
        "ADD_TRANSIENT_BLOCK" to 0x25,
        "STOP_SOUND" to 0x79,
        "SERVER_DATA" to 0x58,
        "SELECT_ADVANCEMENTS_TAB" to 0x57,
        "TAG_QUERY" to 0x7E,
        "DEBUG_BLOCK_VALUE" to 0x1A,
        "DEBUG_CHUNK_VALUE" to 0x1B,
        "DEBUG_ENTITY_VALUE" to 0x1C,
        "DEBUG_EVENT" to 0x1D,
        "DEBUG_SAMPLE" to 0x1E,
        "GAME_TEST_HIGHLIGHT" to 0x29,
        "TEST_INSTANCE_BLOCK_STATUS" to 0x81,
        "TICKING_STATE" to 0x82,
        "TICKING_STEP" to 0x83,
        "INITIALIZE_BORDER" to 0x2C,
        "SET_BORDER_CENTER" to 0x5A,
        "SET_BORDER_LERP_SIZE" to 0x5B,
        "SET_BORDER_SIZE" to 0x5C,
        "SET_BORDER_WARNING_DELAY" to 0x5D,
        "SET_BORDER_WARNING_DISTANCE" to 0x5E,
        "RECIPE_BOOK_REMOVE" to 0x4C,
        "RECIPE_BOOK_SETTINGS" to 0x4D,
        "PLAYER_COMBAT_END" to 0x43,
        "PLAYER_COMBAT_ENTER" to 0x44,
        "BUNDLE_DELIMITER" to 0x00,
        "CHUNKS_BIOMES" to 0x0D,
        "DELETE_CHAT" to 0x1F,
        "DISGUISED_CHAT" to 0x21,
        "PONG_RESPONSE" to 0x3F,
        "SET_CAMERA" to 0x5F,
        "SET_DEFAULT_SPAWN_POSITION" to 0x63,
        "SET_SIMULATION_DISTANCE" to 0x71,
        "PROJECTILE_POWER" to 0x8A,
        "CUSTOM_REPORT_DETAILS" to 0x8B,
        "SERVER_LINKS" to 0x8C,
        "WAYPOINT" to 0x8D,
        "MOVE_VEHICLE" to 0x3A,
        "OPEN_BOOK" to 0x3B,
        "TRANSFER" to 0x84,
        "SET_CHUNK_CACHE_CENTER" to 0x60,
        "START_CONFIGURATION" to 0x78,
        "RESOURCE_PACK_POP" to 0x51,
        "RESOURCE_PACK_PUSH" to 0x52,
        "MOUNT_SCREEN_OPEN" to 0x2A,
        "OPEN_SIGN_EDITOR" to 0x3D,
    )
}














