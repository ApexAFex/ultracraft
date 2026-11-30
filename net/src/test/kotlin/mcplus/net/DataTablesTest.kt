package mcplus.net

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Полнота таблиц из данных игры.
 *
 * Каждая таблица собрана скриптом из `tools/` по отчётам 26.3. Тест проверяет числа,
 * которые заявлены в `docs/PLAN-100.md` (122 компонента, 1991 звук, 78 счётчиков,
 * 40 атрибутов, 40 эффектов): если таблица обрезана или в ней появился дубль, это видно
 * сразу, а не через «в подсказке нет имени».
 */
class DataTablesTest {

    private fun table(name: String): List<List<String>> {
        val file = listOf(
            File("data/$name"),
            File("../data/$name"),
            File("../../data/$name"),
        ).firstOrNull { it.isFile } ?: error("Нет таблицы $name (искал от ${File(".").absolutePath})")
        return file.readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.split('\t') }
    }

    @Test
    fun `all 122 item components have unique ids and names`() {
        val rows = table("components-777.tsv")
        assertEquals(122, rows.size, "Компонентов предметов")
        assertEquals(122, rows.map { it[0] }.toSet().size, "Уникальных номеров компонентов")
        assertEquals(122, rows.map { it[1] }.toSet().size, "Уникальных имён компонентов")
        assertTrue(rows.all { it.size >= 2 && it[1].isNotBlank() })
    }

    @Test
    fun `all 1991 sound events are in the table`() {
        val rows = table("sound-events-777.tsv")
        assertEquals(1991, rows.size, "Звуковых событий")
        assertEquals(1991, rows.map { it[0].toInt() }.toSet().size, "Уникальных номеров звуков")
        assertTrue(rows.all { it[1].startsWith("minecraft:") })
        assertEquals(1990, rows.maxOf { it[0].toInt() }, "Последний номер звука")
    }

    @Test
    fun `all 78 statistics counters are in the table`() {
        val rows = table("stats-777.tsv")
        val custom = rows.filter { it[0] == "custom" }
        assertEquals(78, custom.size, "Счётчиков статистики")
        assertEquals(78, custom.map { it[1] }.toSet().size, "Уникальных номеров счётчиков")
        // Девять строк `type` — это категории экрана статистики.
        assertEquals(9, rows.count { it[0] == "type" }, "Категорий статистики")
    }

    @Test
    fun `attributes and effects tables are complete`() {
        val attributes = table("attributes-777.tsv")
        assertEquals(40, attributes.size, "Атрибутов")
        assertEquals(40, attributes.map { it[0].toInt() }.toSet().size, "Уникальных номеров атрибутов")
        assertTrue(attributes.all { it[1].isNotBlank() })

        val effects = table("effects-777.tsv")
        assertEquals(40, effects.size, "Эффектов")
        assertEquals(40, effects.map { it[0].toInt() }.toSet().size, "Уникальных номеров эффектов")
        assertTrue(effects.all { it[1].isNotBlank() })
    }
}
