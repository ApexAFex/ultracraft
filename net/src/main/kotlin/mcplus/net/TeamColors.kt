package mcplus.net

/**
 * Цвета команд: номера `TeamColor` в порядке ванильного перечисления.
 *
 * Это не красители: у команд свой порядок, начиная с чёрного, и свои оттенки
 * (`ChatFormatting`), поэтому таблицу нельзя взять из `DyeColors`.
 */
object TeamColors {

    private val COLORS = intArrayOf(
        0x000000, // black
        0x0000AA, // dark_blue
        0x00AA00, // dark_green
        0x00AAAA, // dark_aqua
        0xAA0000, // dark_red
        0xAA00AA, // dark_purple
        0xFFAA00, // gold
        0xAAAAAA, // gray
        0x555555, // dark_gray
        0x5555FF, // blue
        0x55FF55, // green
        0x55FFFF, // aqua
        0xFF5555, // red
        0xFF55FF, // light_purple
        0xFFFF55, // yellow
        0xFFFFFF, // white
    )

    fun rgb(id: Int): Int = COLORS.getOrElse(id) { 0xFFFFFF }

    val size: Int get() = COLORS.size
}
