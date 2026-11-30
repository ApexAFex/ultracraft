package mcplus.net

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Форма молнии: восемь сегментов, детерминированность и разумные смещения. */
class LightningShapeTest {

    @Test
    fun `lightning has eight segments from the ground up`() {
        val segments = LightningShape.segments(10.0, 64.0, -5.0, 42)
        assertEquals(8, segments.size)
        assertEquals(64.5, segments[0].second, 0.001)
        assertEquals(71.5, segments[7].second, 0.001)
    }

    @Test
    fun `lightning offsets are deterministic and bounded`() {
        val first = LightningShape.segments(0.0, 0.0, 0.0, 7)
        val second = LightningShape.segments(0.0, 0.0, 0.0, 7)
        assertEquals(first, second)
        // Восемь шагов по 0,35 в каждую сторону — не дальше трёх блоков от точки удара.
        assertTrue(first.all { kotlin.math.abs(it.first) <= 3.0 && kotlin.math.abs(it.third) <= 3.0 })
        assertTrue(first.zipWithNext().any { (a, b) -> a.first != b.first || a.third != b.third })
    }
}
