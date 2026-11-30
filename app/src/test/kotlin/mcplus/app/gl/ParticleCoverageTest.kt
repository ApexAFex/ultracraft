package mcplus.app.gl

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Покрытие частиц: у каждого из 128 типов есть либо спрайт из `textures/particle`,
 * либо честное объяснение, что он рисуется текстурой блока/предмета.
 */
class ParticleCoverageTest {

    private fun particleNames(): List<String> {
        val file = listOf(
            File("data/particles-777.tsv"),
            File("../data/particles-777.tsv"),
            File("../../data/particles-777.tsv"),
        ).firstOrNull { it.isFile } ?: error("Нет data/particles-777.tsv")
        return file.readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .mapNotNull { it.split('\t').getOrNull(1)?.trim()?.ifEmpty { null } }
    }

    @Test
    fun `all 128 particle types have sprites or block textures`() {
        val names = particleNames()
        assertEquals(128, names.size, "Типов частиц в таблице")
        val withoutSprite = names.filter { ParticleTextures.filesFor(it).isEmpty() }
        assertEquals(8, withoutSprite.size, "Без спрайта должны быть только блок/предметные: $withoutSprite")
        assertTrue(withoutSprite.all { ParticleTextures.usesBlockTexture(it) })
        val withSprite = names.count { ParticleTextures.filesFor(it).isNotEmpty() }
        assertEquals(120, withSprite, "Типов со спрайтами")
    }
}
