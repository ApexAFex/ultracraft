package mcplus.net

import java.util.Random

/**
 * Форма молнии: восемь сегментов, смещённых в стороны.
 *
 * Ваниль строит ломаную случайно; у нас смещения детерминированы id сущности, поэтому
 * молния не дрожит между кадрами и её можно проверить тестом без окна.
 */
object LightningShape {

    /** Сколько сегментов в колонне. */
    const val SEGMENTS = 8

    /** Смещения сегментов: (x, y, z) относительно точки удара; первый — на земле. */
    fun segments(x: Double, y: Double, z: Double, id: Int): List<Triple<Double, Double, Double>> {
        val random = Random(id.toLong() * 31 + 7)
        var currentX = x
        var currentZ = z
        val result = ArrayList<Triple<Double, Double, Double>>(SEGMENTS)
        for (segment in 0 until SEGMENTS) {
            result += Triple(currentX, y + segment + 0.5, currentZ)
            currentX += (random.nextDouble() - 0.5) * 0.7
            currentZ += (random.nextDouble() - 0.5) * 0.7
        }
        return result
    }
}
