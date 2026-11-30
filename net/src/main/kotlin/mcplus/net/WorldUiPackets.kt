package mcplus.net

import mcplus.protocol.ByteReader

/** Граница мира: центр, размер и предупреждения. */
data class BorderState(
    val centerX: Double,
    val centerZ: Double,
    val size: Double,
    val lerpTicks: Long = 0L,
    val maxSize: Int = 29_999_984,
    val warningBlocks: Int = 5,
    val warningTime: Int = 15,
)

/** `initialize_border` (0x2C): центр, старый и новый размер, время, максимум и предупреждения. */
fun readInitializeBorder(body: ByteArray): BorderState {
    val reader = ByteReader(body)
    val centerX = reader.readDouble()
    val centerZ = reader.readDouble()
    reader.readDouble() // старый размер
    val size = reader.readDouble()
    val lerpTicks = reader.readVarLong()
    val maxSize = reader.readVarInt()
    val warningBlocks = reader.readVarInt()
    val warningTime = reader.readVarInt()
    return BorderState(centerX, centerZ, size, lerpTicks, maxSize, warningBlocks, warningTime)
}

fun readBorderCenter(body: ByteArray): Pair<Double, Double> {
    val reader = ByteReader(body)
    return reader.readDouble() to reader.readDouble()
}

/** `set_border_lerp_size` (0x5B): старый и новый размер и время перехода. */
fun readBorderLerpSize(body: ByteArray): Triple<Double, Double, Long> {
    val reader = ByteReader(body)
    val oldSize = reader.readDouble()
    val newSize = reader.readDouble()
    return Triple(oldSize, newSize, reader.readVarLong())
}

fun readBorderSize(body: ByteArray): Double = ByteReader(body).readDouble()

fun readBorderWarningDelay(body: ByteArray): Int = ByteReader(body).readVarInt()

fun readBorderWarningDistance(body: ByteArray): Int = ByteReader(body).readVarInt()

/** `recipe_book_remove` (0x4C): список номеров рецептов. */
fun readRecipeBookRemove(body: ByteArray): List<Int> {
    val reader = ByteReader(body)
    val count = reader.readVarInt()
    require(count in 0..8192) { "Рецептов на удаление: $count" }
    return List(count) { reader.readVarInt() }
}

/** Настройки книги рецептов: четыре книги по два флага (открыта, фильтр). */
data class RecipeBookSettings(
    val craftingOpen: Boolean,
    val craftingFiltering: Boolean,
    val furnaceOpen: Boolean,
    val furnaceFiltering: Boolean,
    val blastOpen: Boolean,
    val blastFiltering: Boolean,
    val smokerOpen: Boolean,
    val smokerFiltering: Boolean,
)

/** `select_advancements_tab` (0x57): идентификатор вкладки. */
fun readSelectAdvancementsTab(body: ByteArray): String = ByteReader(body).readString()

/** `tag_query` (0x7E): номер транзакции и NBT-тег набора. */
data class TagQuery(val transactionId: Int, val tag: mcplus.protocol.nbt.NbtTag)

fun readTagQuery(body: ByteArray): TagQuery {
    val reader = ByteReader(body)
    val transactionId = reader.readVarInt()
    val tag = mcplus.protocol.nbt.NbtReader.read(reader)
    return TagQuery(transactionId, tag)
}

fun readRecipeBookSettings(body: ByteArray): RecipeBookSettings {
    val reader = ByteReader(body)
    return RecipeBookSettings(
        craftingOpen = reader.readBoolean(),
        craftingFiltering = reader.readBoolean(),
        furnaceOpen = reader.readBoolean(),
        furnaceFiltering = reader.readBoolean(),
        blastOpen = reader.readBoolean(),
        blastFiltering = reader.readBoolean(),
        smokerOpen = reader.readBoolean(),
        smokerFiltering = reader.readBoolean(),
    )
}

