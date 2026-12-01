package mcplus.app.gl

import mcplus.net.ActiveEffect
import mcplus.net.BossBar
import mcplus.net.ChatLine
import mcplus.net.Inventory
import mcplus.net.ItemStats
import mcplus.net.MenuLayout
import mcplus.net.OpenContainer
import mcplus.net.StyledRun
import mcplus.net.StyledText
import mcplus.net.Vitals
import java.io.Closeable
import kotlin.math.abs
import kotlin.math.floor

/**
 * Метка на полосе локаторов: пеленг от направления взгляда (0 — вперёд), расстояние и цвет.
 */
data class LocatorMarker(val bearing: Float, val distance: Double, val color: Int)

/**
 * HUD поверх сцены: хотбар, здоровье, голод, опыт, прицел и экран смерти.
 *
 * Ничего не считает: числа берёт из [Vitals] и [Inventory] (их прислал сервер), геометрию —
 * из [HudLayout]. Спрайты — из установки игрока ([HudSprites]); если игры нет, те же места
 * рисуются прямоугольниками, чтобы HUD не исчезал целиком.
 */
class Hud(
    private val renderer: HudRenderer,
    private val text: TextRenderer?,
    private val atlas: TextureAtlas,
    private val width: Int,
    private val height: Int,
    private val itemStats: ItemStats = ItemStats.EMPTY,
) : Closeable {

    fun draw(
        inventory: Inventory?,
        vitals: Vitals?,
        bossBars: List<BossBar>,
        effects: List<ActiveEffect>,
        itemName: String?,
        itemNameAlpha: Float,
        /** Карта в руке: номер карты и её картинка (null — карты нет). */
        heldMapId: Int = -1,
        mapImage: ((Int) -> mcplus.net.MapData.Image?)? = null,
        mapColor: (Byte) -> Int = { mcplus.net.MapColors.FALLBACK },
        mapDecorations: (Int) -> List<mcplus.net.MapData.Decoration> = { emptyList() },
        /** Масштаб карты для подписи под ней. */
        mapScale: (Int) -> Int? = { null },
        /** Подписи значков (легенда под картой). */
        mapLegend: (Int) -> List<String> = { emptyList() },
        /** Нарисовать две пробные метки на карте (--map): живых меток нет. */
        mapDemoMarkers: Boolean = false,
        /** Остаток и максимум прочности предмета в руке (или null). */
        durability: Pair<Int, Int>? = null,
        /** Готовность удара: 0 сразу после удара, 1 когда перезарядка прошла. */
        attackCooldown: Float = 1f,
        /** Доля запаса воздуха под водой; null — рисовать пузырьки не нужно. */
        air: Float? = null,
        /** Перезарядка предметов в хотбаре: номер слота → доля оставшегося времени. */
        hotbarCooldowns: Map<Int, Float> = emptyMap(),
    ) {
        val s = HudLayout.scale(height).toFloat()
        renderer.begin()

        val armourPoints = inventory?.armourPoints() ?: 0
        drawHotbar(inventory, s, hotbarCooldowns)
        drawOffhand(inventory, s)
        if (attackCooldown < 1f && inventory != null) {
            // Слот в руке темнеет, пока идёт перезарядка удара: так видно, что рано бить.
            val slot = HudLayout.hotbarSlot(inventory.selected, width, height)
            renderer.rect(slot, 0x000000, (1f - attackCooldown.coerceIn(0f, 1f)) * 0.55f)
        }
        drawDurability(inventory, durability, s)
        drawBossBars(bossBars)
        drawEffects(effects, s)
        // Карта в руке: рисуем её настоящими цветами клеток, как в ванили, — иначе
        // заполненная карта выглядит обычной иконкой предмета.
        if (heldMapId >= 0 && mapImage != null) {
            drawHeldMap(
                heldMapId, mapImage, mapColor, mapDecorations, mapDemoMarkers,
                mapScale, mapLegend,
            )
        }
        if (vitals != null) {
            drawArmour(armourPoints)
            drawHearts(vitals)
            drawFood(vitals)
            drawExperience(vitals)
            if (air != null && air < 1f) drawAir(air)
        }
        drawCrosshair(s)
        renderer.draw()

        val labels = ArrayList<TextRenderer.ScreenLabel>(12 + bossBars.size)
        if (inventory != null) appendCounts(labels, inventory, s)
        if (vitals != null && vitals.level > 0) appendLevel(labels, vitals, s)
        appendBossBarNames(labels, bossBars, s)
        appendEffectTimes(labels, effects, s)
        if (labels.isNotEmpty()) text?.drawScreen(labels)

        if (itemName != null && itemNameAlpha > 0.01f) {
            text?.drawScreen(listOf(itemNameLabel(itemName, s, armourPoints > 0)), alpha = itemNameAlpha)
        }
    }

    /** Экран смерти: затемнение, заголовок и кнопка возрождения. */
    fun drawDeathScreen(where: String? = null, worldName: String? = null, cause: String? = null) {
        val s = HudLayout.scale(height).toFloat()
        renderer.begin()
        renderer.rect(0f, 0f, width.toFloat(), height.toFloat(), 0x300000, 0.65f)

        val button = HudLayout.respawnButton(width, height)
        val quit = HudLayout.quitButton(width, height)
        renderer.rect(button, 0x2A2A2A, 0.92f)
        renderer.rect(button.x, button.y, button.width, s, 0xFFFFFF, 0.35f)
        renderer.rect(quit, 0x2A2A2A, 0.92f)
        renderer.draw()

        val titleScale = s * 3f
        val title = "Вы умерли"
        val hint = "R или клик — возродиться"
        val respawn = "Возродиться"
        val quitLabel = "В главное меню"
        val labels = listOf(
            TextRenderer.ScreenLabel(
                (width - (text?.textWidth(title, titleScale) ?: 0f)) / 2f,
                height * 0.30f,
                title,
                titleScale,
            ),
            TextRenderer.ScreenLabel(
                (width - (text?.textWidth(where ?: "", s * 0.8f) ?: 0f)) / 2f,
                height * 0.30f + 34f * s,
                where ?: "",
                s * 0.8f,
                0xC0C0C0,
            ),
            TextRenderer.ScreenLabel(
                (width - (text?.textWidth(worldName ?: "", s * 0.7f) ?: 0f)) / 2f,
                height * 0.30f + 46f * s,
                worldName ?: "",
                s * 0.7f,
                0x9FB8D0,
            ),
            TextRenderer.ScreenLabel(
                (width - (text?.textWidth(cause ?: "", s * 0.7f) ?: 0f)) / 2f,
                height * 0.30f + 58f * s,
                cause ?: "",
                s * 0.7f,
                0xC08080,
            ),
            TextRenderer.ScreenLabel(
                button.centreX - (text?.textWidth(respawn, s) ?: 0f) / 2f,
                button.centreY - 4f * s,
                respawn,
                s,
            ),
            TextRenderer.ScreenLabel(
                quit.centreX - (text?.textWidth(quitLabel, s) ?: 0f) / 2f,
                quit.centreY - 4f * s,
                quitLabel,
                s,
            ),
            TextRenderer.ScreenLabel(
                button.centreX - (text?.textWidth(hint, s * 0.7f) ?: 0f) / 2f,
                quit.bottom + 8f * s,
                hint,
                s * 0.7f,
            ),
        )
        // Кнопка без шрифта остаётся прямоугольником: без надписи её всё равно видно.
        if (text != null) text.drawScreen(labels)
    }

    /** Прямоугольник кнопки «возродиться» — по нему проверяется клик. */
    fun respawnButton(): HudRect = HudLayout.respawnButton(width, height)

    /** Кнопка «В главное меню» на экране смерти. */
    fun quitButton(): HudRect = HudLayout.quitButton(width, height)

    /** Боковая панель табло: заголовок и строки «имя — очки» справа сверху. */
    fun drawScoreboard(title: StyledText, entries: List<Pair<StyledText, Int>>) {
        val text = this.text ?: return
        if (entries.isEmpty()) return
        val s = HudLayout.scale(height).toFloat()
        val labels = ArrayList<TextRenderer.ScreenLabel>()

        fun widthOf(value: StyledText): Float =
            value.runs.sumOf { text.textWidth(it.text, s).toDouble() }.toFloat()

        val rows = entries.map { (name, value) -> name to "  $value" }
        val titleWidth = widthOf(title)
        val widest = maxOf(
            titleWidth,
            rows.maxOf { (name, value) -> widthOf(name) + text.textWidth(value, s) },
        )
        val right = width - 4f * s
        val left = right - widest - 6f * s
        // Табло стоит по центру справа, как в ванили, — иначе тост достижения ложится на него.
        val panelHeight = (rows.size + 1) * 10f * s + 4f * s
        var y = (height - panelHeight) / 2f + 2f * s

        renderer.begin()
        renderer.rect(left - 3f * s, y - 2f * s, widest + 10f * s, panelHeight, 0x000000, 0.45f)
        renderer.draw()

        /** Кладёт куски строки подряд, начиная с [startX], и возвращает конец. */
        fun emit(styled: StyledText, startX: Float, rowY: Float, fallback: Int = 0xFFFFFF): Float {
            var pen = startX
            for (run in styled.runs) {
                labels += TextRenderer.ScreenLabel(pen, rowY, run.text, s, run.color)
                pen += text.textWidth(run.text, s)
            }
            if (styled.runs.isEmpty()) {
                labels += TextRenderer.ScreenLabel(pen, rowY, styled.text, s, fallback)
                pen += text.textWidth(styled.text, s)
            }
            return pen
        }

        emit(title, left, y)
        y += 10f * s
        for ((name, value) in rows) {
            val end = emit(name, left, y)
            // Число красим цветом последнего куска имени: так подписи не пестрят.
            val color = name.runs.lastOrNull()?.color ?: 0xFFFFFF
            labels += TextRenderer.ScreenLabel(end, y, value, s, color)
            y += 10f * s
        }
        text.drawScreen(labels)
    }

    /** Синеватый слой под водой: без него вода не читается как вода. */
    fun drawWaterOverlay(alpha: Float) {
        if (alpha <= 0.01f) return
        renderer.begin()
        renderer.rect(0f, 0f, width.toFloat(), height.toFloat(), 0x1A3C6E, alpha)
        renderer.draw()
    }

    /** Затемнение от слепоты и тьмы: чёрный слой поверх кадра. */
    fun drawDarknessOverlay(alpha: Float) {
        if (alpha <= 0.01f) return
        renderer.begin()
        renderer.rect(0f, 0f, width.toFloat(), height.toFloat(), 0x000000, alpha.coerceIn(0f, 1f))
        renderer.draw()
    }

    /** Строка действия над хотбаром (например, «Нажмите, чтобы продолжить»). */
    fun drawActionBar(value: String, alpha: Float = 1f) {
        if (alpha <= 0.01f) return
        val text = this.text ?: return
        val s = HudLayout.scale(height).toFloat()
        val bar = HudLayout.hotbar(width, height)
        val scale = s * 0.9f
        val widthPx = text.textWidth(value, scale)
        text.drawScreen(
            listOf(TextRenderer.ScreenLabel((width - widthPx) / 2f, bar.y - 40f * s, value, scale)),
            alpha = alpha,
        )
    }

    /** Строка субтитров: что именно прозвучало, над хотбаром. */
    fun drawSubtitle(value: String, alpha: Float = 1f) {
        if (alpha <= 0.01f) return
        val text = this.text ?: return
        val s = HudLayout.scale(height).toFloat()
        val bar = HudLayout.hotbar(width, height)
        val scale = s * 0.85f
        val widthPx = text.textWidth(value, scale)
        text.drawScreen(
            listOf(
                TextRenderer.ScreenLabel(
                    (width - widthPx) / 2f,
                    bar.y - 24f * s,
                    value,
                    scale,
                ),
            ),
            alpha = alpha,
        )
    }

    /** Большой заголовок и подзаголовок по центру, гаснут через несколько секунд. */
    fun drawTitle(title: String, subtitle: String?, alpha: Float) {
        val text = this.text ?: return
        if (alpha <= 0.01f) return
        val s = HudLayout.scale(height).toFloat()
        val titleScale = s * 2.4f
        val labels = ArrayList<TextRenderer.ScreenLabel>()
        labels += TextRenderer.ScreenLabel(
            (width - text.textWidth(title, titleScale)) / 2f,
            height * 0.28f,
            title,
            titleScale,
        )
        if (subtitle != null) {
            labels += TextRenderer.ScreenLabel(
                (width - text.textWidth(subtitle, s * 1.2f)) / 2f,
                height * 0.28f + 18f * s,
                subtitle,
                s * 1.2f,
            )
        }
        text.drawScreen(labels, alpha = alpha)
    }

    /** Тост достижения справа сверху: заголовок с цветами и подпись вида достижения. */
    fun drawToast(toast: mcplus.net.Advancements.Toast, alpha: Float) {
        if (alpha <= 0.01f) return
        val text = this.text ?: return
        val title = toast.title
        val s = HudLayout.scale(height).toFloat()
        val titleWidth = title.runs.sumOf { text.textWidth(it.text, s * 0.85f).toDouble() }.toFloat()
        val boxWidth = maxOf(150f * s, titleWidth + 16f * s)
        val x = width - boxWidth - 6f * s
        val y = height * 0.08f
        renderer.begin()
        renderer.rect(x, y, boxWidth, 34f * s, 0x101018, 0.92f * alpha)
        renderer.rect(x, y, 3f * s, 34f * s, 0xFFD24A, alpha)
        renderer.draw()
        val labels = ArrayList<TextRenderer.ScreenLabel>()
        labels += TextRenderer.ScreenLabel(x + 8f * s, y + 4f * s, toastLabel(toast.type), s * 0.65f, 0xFFD24A)
        var pen = x + 8f * s
        for (run in title.runs) {
            labels += TextRenderer.ScreenLabel(pen, y + 18f * s, run.text, s * 0.85f, run.color)
            pen += text.textWidth(run.text, s * 0.85f)
        }
        text.drawScreen(labels, alpha = alpha)
    }

    /** Подпись тоста: вид достижения задаёт текст, как в ванили. */
    private fun toastLabel(type: Int): String = when (type) {
        1 -> mcplus.net.Language.translate("advancements.toast.challenge") ?: "Challenge Complete!"
        2 -> mcplus.net.Language.translate("advancements.toast.goal") ?: "Goal Reached!"
        else -> mcplus.net.Language.translate("advancements.toast.task") ?: "Advancement Made!"
    }

    /**
     * Экран статистики: заголовок, вид счётчика и строки «название — число».
     *
     * Рисуется в экранном слое поверх затемнённого мира, как экран достижений. Строки идут
     * по убыванию значения; [scroll] сдвигает список, если он не помещается.
     */
    fun drawStatisticsScreen(
        category: String,
        rows: List<StatisticsScreen.Row>,
        scroll: Int,
        /** Какой вид счётчика выбран: его строка в колонке подсвечена. */
        selectedType: Int = 0,
        /** Слой иконки по имени предмета (null — рисовать без иконок). */
        iconLayer: ((String) -> Int)? = null,
        /** Строка поиска: ей фильтруются счётчики. */
        query: String = "",
    ) {
        val text = this.text ?: return
        val s = HudLayout.scale(height).toFloat()
        renderer.begin()
        renderer.rect(0f, 0f, width.toFloat(), height.toFloat(), 0x06090F, 0.9f)
        renderer.draw()

        // Колонка видов счётчиков слева шире, чем отступ для текста:содержимое начинается
        // правее неё, иначе названия строк наезжают на названия видов.
        val listXForLayout = width * 0.02f
        val left = maxOf(width * 0.12f, listXForLayout + 100f * s)
        val top = height * 0.10f
        val labels = ArrayList<TextRenderer.ScreenLabel>()
        labels += TextRenderer.ScreenLabel(left, top, "Статистика", s * 1.6f)
        // Сколько счётчиков в выбранном виде: иначе непонятно, список кончился или нет.
        labels += TextRenderer.ScreenLabel(left, top + 26f * s, "$category — ${rows.size}", s * 1.1f)
        // Поиск: подсказка и то, что уже набрано.
        labels += TextRenderer.ScreenLabel(
            left, top + 40f * s,
            if (query.isEmpty()) "Поиск: начните печатать" else "Поиск: " + query,
            s * 0.9f,
            if (query.isEmpty()) 0x9099A8 else 0xFFE7A0,
        )

        // Колонка видов счётчиков слева: по ней переключаются мышью, как в игре.
        val listX = width * 0.02f
        var listY = top + 56f * s
        val categories = ArrayList<Pair<Int, HudRect>>(StatisticsScreen.TYPES.size)
        for (type in StatisticsScreen.TYPES) {
            val rect = HudRect(listX, listY - 1f * s, 92f * s, 13f * s)
            categories += type to rect
            if (type == selectedType) {
                renderer.begin()
                renderer.rect(rect, 0x2E3A55, 0.85f)
                renderer.draw()
            }
            labels += TextRenderer.ScreenLabel(
                listX + 3f * s, listY, StatisticsScreen.shortTitleOf(type), s * 0.85f,
                if (type == selectedType) 0xFFFF88 else 0xC0C0C0,
            )
            listY += 14f * s
        }
        statisticsCategories = categories

        if (rows.isEmpty()) {
            labels += TextRenderer.ScreenLabel(left, top + 56f * s, "Пока ничего не накоплено", s)
        } else {
            val visible = StatisticsScreen.visibleRows(height)
            val from = scroll.coerceIn(0, maxOf(0, rows.size - visible))
            var y = top + 56f * s
            // Иконки предметов: в игре у строк статистики они есть, и по ним видно,
            // о каком предмете речь, даже если имя обрезано.
            val icons = if (iconLayer != null) ArrayList<Pair<HudRect, Int>>() else null
            for (row in rows.drop(from).take(visible)) {
                val iconName = row.icon
                val layer = if (iconLayer != null && iconName != null) iconLayer(iconName) else 0
                if (icons != null && layer > 0) {
                    icons += HudRect(left, y - 1f * s, 11f * s, 11f * s) to layer
                    labels += TextRenderer.ScreenLabel(left + 14f * s, y, row.name, s)
                } else {
                    labels += TextRenderer.ScreenLabel(left, y, row.name, s)
                }
                labels += TextRenderer.ScreenLabel(width * 0.72f, y, row.text, s)
                y += 14f * s
            }
            if (icons != null && icons.isNotEmpty()) {
                renderer.begin()
                for ((rect, layer) in icons) renderer.icon(rect, layer)
                renderer.draw()
            }
            if (rows.size > visible) {
                labels += TextRenderer.ScreenLabel(
                    left, top + (56f + visible * 14f) * s,
                    "${from + 1}…${(from + visible).coerceAtMost(rows.size)} из ${rows.size}",
                    s * 0.8f,
                )
            } else {
                // Сколько всего счётчиков в виде: иначе непонятно, список кончился или нет.
                labels += TextRenderer.ScreenLabel(
                    left, top + (56f + visible * 14f) * s,
                    "всего ${rows.size}",
                    s * 0.8f,
                    0x8A94A0,
                )
            }
        }
        text.drawScreen(labels)
    }

    /**
     * Экран чтения книги: затемнение, «бумага», заголовок, автор и строки страницы.
     *
     * @param lines строки текущего экрана — их уже разбил [BookScreen], чтобы рисование
     *   не занималось переносами слов
     */
    fun drawBookScreen(
        title: String,
        author: String?,
        lines: List<String>,
        index: Int,
        total: Int,
        width: Int,
        height: Int,
    ) {
        val text = this.text ?: return
        val s = HudLayout.scale(height).toFloat()
        renderer.begin()
        renderer.rect(0f, 0f, width.toFloat(), height.toFloat(), 0x0A0806, 0.88f)
        renderer.draw()

        val panel = BookScreen.panel(width, height)
        renderer.begin()
        renderer.rect(panel, 0xE8DCC0, 0.97f)
        renderer.rect(panel.x, panel.y, panel.width, 2f * s, 0x6B4A2A, 0.95f)
        renderer.rect(panel.x, panel.bottom - 2f * s, panel.width, 2f * s, 0x6B4A2A, 0.95f)
        renderer.rect(panel.x, panel.y, 2f * s, panel.height, 0x6B4A2A, 0.95f)
        renderer.rect(panel.right - 2f * s, panel.y, 2f * s, panel.height, 0x6B4A2A, 0.95f)
        renderer.draw()

        val labels = ArrayList<TextRenderer.ScreenLabel>()
        labels += TextRenderer.ScreenLabel(panel.x + 10f * s, panel.y + 8f * s, title, s, 0x3A2415, shadow = false)
        author?.let {
            labels += TextRenderer.ScreenLabel(
                panel.x + 10f * s, panel.y + 20f * s, "автор $it", s * 0.8f, 0x6B4A2A, shadow = false,
            )
        }
        var y = panel.y + 34f * s
        for (line in lines) {
            labels += TextRenderer.ScreenLabel(panel.x + 10f * s, y, line, s * 0.85f, 0x2A1B10, shadow = false)
            y += 10f * s
        }
        labels += TextRenderer.ScreenLabel(
            panel.x + 10f * s, panel.bottom - 14f * s,
            "${index + 1}/$total   клик или стрелки влево/вправо, Esc — закрыть",
            s * 0.7f, 0x6B4A2A, shadow = false,
        )
        text.drawScreen(labels)
    }

    /**
     * Книга рецептов: вкладки категорий слева и сетка результатов справа.
     *
     * Зелёная рамка — рецепт, который собирается прямо сейчас: [craftCheck] считается по
     * инвентарю, поэтому подсветка честная, а не «в книге вообще есть».
     *
     * @return прямоугольники вкладок и иконок — по ним кликает вызывающий.
     */
    fun drawRecipeBookScreen(
        tabs: List<Int>,
        counts: Map<Int, Int>,
        selected: Int,
        recipes: List<mcplus.net.Recipe>,
        page: Int,
        itemName: (Int) -> String?,
        iconLayer: (String) -> Int,
        /** Имя для текста: переведённое. Для иконок нужно техническое — выше itemName. */
        displayName: (Int) -> String? = itemName,
        mouseX: Double,
        mouseY: Double,
        craftCheck: (mcplus.net.Recipe) -> mcplus.net.CraftCheck = { mcplus.net.CraftCheck() },
        notice: String? = null,
    ): RecipeBookLayout {
        val text = this.text ?: return RecipeBookLayout(emptyList(), emptyList())
        val s = HudLayout.scale(height).toFloat()
        renderer.begin()
        renderer.rect(0f, 0f, width.toFloat(), height.toFloat(), 0x0A0806, 0.92f)
        renderer.draw()

        val panel = HudRect(16f * s, 12f * s, width - 32f * s, height - 24f * s)
        renderer.begin()
        renderer.rect(panel, 0x2A1F16, 0.97f)
        renderer.draw()

        val labels = ArrayList<TextRenderer.ScreenLabel>()
        labels += TextRenderer.ScreenLabel(panel.x + 8f * s, panel.y + 6f * s, "Книга рецептов", s * 1.3f)
        val perPage = RecipeBookScreen.perPage(height)
        val pages = RecipeBookScreen.pageCount(recipes.size, perPage)
        labels += TextRenderer.ScreenLabel(
            panel.x + 8f * s, panel.y + 22f * s,
            "${mcplus.net.RecipeCategories.titleOf(selected)} — ${recipes.size}, " +
                "страница ${page.coerceIn(0, pages - 1) + 1} из $pages",
            s * 0.85f, 0xD8C4A0,
        )

        // Вкладки категорий слева, как в игре.
        val tabX = panel.x + 8f * s
        var tabY = panel.y + 42f * s
        val tabRects = ArrayList<HudRect>(tabs.size)
        // Список категорий не должен уезжать под подсказку: показываем столько, сколько влезает.
        val shownTabs = tabs.take(RecipeBookScreen.maxTabs(panel.height, s))
        for (category in shownTabs) {
            val rect = HudRect(tabX, tabY - 1f * s, 96f * s, 14f * s)
            tabRects += rect
            if (category == selected) {
                renderer.begin()
                renderer.rect(rect, 0x4A3524, 0.95f)
                renderer.draw()
            }
            labels += TextRenderer.ScreenLabel(
                tabX + 3f * s, tabY, RecipeBookScreen.tabTitle(category, counts[category] ?: 0),
                s * 0.8f, if (category == selected) 0xFFE7A0 else 0xB8A891,
            )
            tabY += 15f * s
        }

        // Сетка результатов: под курсором рамка и подсказка.
        val gridX = panel.x + 112f * s
        val gridY = panel.y + 42f * s
        val shown = RecipeBookScreen.pageSlice(recipes, page, perPage)
        val hovered = RecipeBookScreen.indexAt(
            (mouseX - gridX).toFloat(), (mouseY - gridY).toFloat(), height,
        )
        val icons = ArrayList<Pair<HudRect, Int>>(shown.size)
        val slots = ArrayList<HudRect>(shown.size)
        val hits = ArrayList<Pair<HudRect, mcplus.net.Recipe>>(shown.size)
        val ready = ArrayList<Pair<HudRect, Int>>(shown.size)
        for ((index, recipe) in shown.withIndex()) {
            val (dx, dy) = RecipeBookScreen.cellOrigin(index)
            val rect = HudRect(
                gridX + dx, gridY + dy,
                RecipeBookScreen.ICON * s, RecipeBookScreen.ICON * s,
            )
            // Тёмная подложка слота: без неё иконки сливаются в сплошное пятно.
            val slot = HudRect(rect.x - 2f * s, rect.y - 2f * s, rect.width + 4f * s, rect.height + 4f * s)
            slots += slot
            hits += rect to recipe
            RecipeBookScreen.highlightColor(craftCheck(recipe))?.let { ready += slot to it }
            val name = itemName(recipe.result)
            val layer = if (name != null) iconLayer(name) else 0
            if (layer > 0) icons += rect to layer
        }
        if (slots.isNotEmpty()) {
            renderer.begin()
            for (rect in slots) renderer.rect(rect, 0x140D08, 0.9f)
            renderer.draw()
        }
        // Подложка у того, что собирается: зелёная — точно, оранжевая — набор проверит сервер.
        if (ready.isNotEmpty()) {
            renderer.begin()
            for ((rect, colour) in ready) renderer.rect(rect, colour, 0.42f)
            renderer.draw()
        }
        shown.getOrNull(hovered)?.let { _ ->
            val (dx, dy) = RecipeBookScreen.cellOrigin(hovered)
            renderer.begin()
            renderer.rect(
                HudRect(
                    gridX + dx - 2f * s, gridY + dy - 2f * s,
                    (RecipeBookScreen.ICON + 4f) * s, (RecipeBookScreen.ICON + 4f) * s,
                ),
                0xFFE7A0, 0.35f,
            )
            renderer.draw()
        }
        if (icons.isNotEmpty()) {
            renderer.begin()
            for ((rect, layer) in icons) renderer.icon(rect, layer)
            renderer.draw()
        }

        val footerY = panel.bottom - 42f * s
        val hoveredRecipe = shown.getOrNull(hovered)
        if (hoveredRecipe != null) {
            var lineY = footerY
            for (line in RecipeBookScreen.tooltip(hoveredRecipe, displayName)) {
                labels += TextRenderer.ScreenLabel(gridX, lineY, line, s * 0.9f)
                lineY += 12f * s
            }
            val check = craftCheck(hoveredRecipe)
            RecipeBookScreen.craftLine(check, displayName, hoveredRecipe.kind)?.let { line ->
                labels += TextRenderer.ScreenLabel(
                    gridX, lineY, line, s * 0.9f,
                    if (check.craftable) 0x8FE06A else 0xD9A05A,
                )
            }
        } else {
            labels += TextRenderer.ScreenLabel(
                gridX, footerY, "Наведи на предмет — покажу, из чего он", s * 0.85f, 0x9A8A78,
            )
        }
        labels += TextRenderer.ScreenLabel(
            panel.x + 8f * s, panel.bottom - 12f * s,
            "B — закрыть, ←/→ — категория, колесо — страница, ЛКМ — скрафтить", s * 0.75f, 0x8A7A68,
        )
        if (notice != null) {
            labels += TextRenderer.ScreenLabel(panel.x + 8f * s, panel.bottom - 26f * s, notice, s * 0.8f, 0xE08A5A)
        }
        text.drawScreen(labels)
        return RecipeBookLayout(tabRects, hits)
    }

    /**
     * Экран достижений: вкладки, дерево, значки и подсказка под курсором.
     *
     * @return прямоугольники вкладок — по ним кликает вызывающий.
     */
    /**
     * Отслеживаемое достижение в правом верхнем углу, как в ванили.
     *
     * Показывается, пока достижение не выполнено, и не мешает чату: рисуется под ним.
     */
    fun drawTrackedAdvancement(
        lines: List<String>,
        /** Слой иконки достижения (0 — без иконки). */
        iconLayer: Int = 0,
        /** Доля выполнения для полоски (null — полоски нет). */
        fraction: Float? = null,
    ) {
        if (lines.isEmpty()) return
        val text = this.text ?: return
        val s = HudLayout.scale(height).toFloat()
        val widest = lines.maxOf { text.textWidth(it, s * 0.85f) }
        // Иконка слева от текста и полоска под ним — как в ванили.
        val iconSize = 14f * s
        val shift = if (iconLayer > 0) iconSize + 3f * s else 0f
        val patternWidth = widest + shift
        val left = width - patternWidth - 8f * s
        var y = 6f * s
        val height = lines.size * 10f * s + (if (fraction != null) 4f * s else 0f) + 4f * s
        renderer.begin()
        renderer.rect(left - 4f * s, y - 2f * s, patternWidth + 8f * s, height, 0x000000, 0.45f)
        if (fraction != null) {
            val barWidth = patternWidth
            renderer.rect(left, y + height - 4f * s, barWidth, 2f * s, 0x202020, 0.9f)
            renderer.rect(left, y + height - 4f * s, barWidth * fraction, 2f * s, 0x60D060, 1f)
        }
        renderer.draw()
        if (iconLayer > 0) {
            renderer.begin()
            renderer.icon(
                HudRect(left, y - 1f * s, iconSize, iconSize), iconLayer, 1f,
            )
            renderer.draw()
        }
        val labels = lines.mapIndexed { index, line ->
            TextRenderer.ScreenLabel(
                left + shift, y + index * 10f * s, line, s * 0.85f,
                if (index == 0) 0xFFE7A0 else 0xC0C0C0,
            )
        }
        text.drawScreen(labels)
    }

    fun drawAdvancementsScreen(
        tabs: List<AdvancementsScreen.Tab>,
        selected: Int,
        itemName: (Int) -> String?,
        mouseX: Double,
        mouseY: Double,
    ): List<HudRect> {
        val text = this.text ?: return emptyList()
        if (tabs.isEmpty()) {
            val s = HudLayout.scale(height).toFloat()
            renderer.begin()
            renderer.rect(0f, 0f, width.toFloat(), height.toFloat(), 0x06090F, 0.9f)
            renderer.draw()
            text.drawScreen(
                listOf(
                    TextRenderer.ScreenLabel(
                        (width - text.textWidth("Достижения ещё не пришли", s)) / 2f,
                        height * 0.45f,
                        "Достижения ещё не пришли",
                        s,
                        0x9FB8D0,
                    ),
                ),
            )
            return emptyList()
        }
        val s = HudLayout.scale(height).toFloat()
        val panel = HudRect(20f * s, 16f * s, width - 40f * s, height - 32f * s)
        val tabWidth = 40f * s
        val tabHeight = 16f * s
        val tabY = panel.y + 30f * s
        val tabRects = ArrayList<HudRect>(tabs.size)
        for (index in tabs.indices) {
            tabRects += HudRect(panel.x + 6f * s + index * (tabWidth + 5f * s), tabY, tabWidth, tabHeight)
        }

        val index = selected.coerceIn(0, tabs.lastIndex)
        val tab = tabs[index]
        val treeArea = HudRect(
            panel.x + 8f * s,
            tabY + tabHeight + 8f * s,
            panel.width - 16f * s,
            panel.bottom - (tabY + tabHeight + 8f * s) - 8f * s,
        )
        val layout = AdvancementsScreen.layoutFor(tab.nodes, treeArea, s)
        val step = layout.step
        val icon = layout.icon
        val centerX = layout.centerX
        val centerY = layout.centerY
        val visible = tab.nodes.filter(AdvancementsScreen::visible)
        val byId = visible.associateBy { it.id }
        val hovered = AdvancementsScreen.hit(visible, centerX, centerY, step, icon, mouseX, mouseY)

        // Панель и вкладки.
        renderer.begin()
        renderer.rect(0f, 0f, width.toFloat(), height.toFloat(), 0x06090F, 0.9f)
        renderer.rect(panel, 0x121821, 0.97f)
        for ((tabIndex, rect) in tabRects.withIndex()) {
            val color = when {
                tabIndex == index -> 0x2F4E6B
                rect.contains(mouseX, mouseY) -> 0x24384C
                else -> 0x1A2430
            }
            renderer.rect(rect, color, 1f)
        }
        renderer.draw()

        // Линии дерева и значки: сначала связи, затем иконки.
        renderer.begin()
        for (node in visible) {
            val parent = node.parent?.let { byId[it] } ?: continue
            val from = AdvancementsScreen.nodeRect(parent, centerX, centerY, step, icon)
            val to = AdvancementsScreen.nodeRect(node, centerX, centerY, step, icon)
            // Связь рисуется точками: у мелочи нет шейдера линий, а сплошной прямоугольник
            // под произвольным углом здесь не повернуть.
            val color = if (node.done) 0x8FD46A else 0x5A6570
            val dots = 8
            for (dot in 1 until dots) {
                val t = dot.toFloat() / dots
                val dotX = from.centreX + (to.centreX - from.centreX) * t
                val dotY = from.centreY + (to.centreY - from.centreY) * t
                renderer.rect(dotX - 1.5f * s, dotY - 1.5f * s, 3f * s, 3f * s, color, 0.9f)
            }
        }
        for (node in visible) {
            val rect = AdvancementsScreen.nodeRect(node, centerX, centerY, step, icon)
            // Пустое имя значит «иконки нет» (бывает у служебных узлов): рисуем слот, а не
            // пурпурную заглушку, которая выглядит как ошибка загрузки.
            val name = itemName(node.iconId)?.takeIf { it.isNotBlank() }
            val layer = name?.let { atlas.layerForItem(it) } ?: -1
            if (layer >= 0) renderer.icon(rect, layer) else renderer.rect(rect, 0x3A4450, 1f)
        }
        renderer.draw()

        // Рамки: выполненное — зелёное, остальное притемнено.
        renderer.begin()
        for (node in visible) {
            val rect = AdvancementsScreen.nodeRect(node, centerX, centerY, step, icon)
            if (node.done) {
                val border = 2f * s
                renderer.rect(rect.x - border, rect.y - border, rect.width + border * 2f, border, 0x8FD46A, 1f)
                renderer.rect(rect.x - border, rect.bottom, rect.width + border * 2f, border, 0x8FD46A, 1f)
                renderer.rect(rect.x - border, rect.y, border, rect.height, 0x8FD46A, 1f)
                renderer.rect(rect.right, rect.y, border, rect.height, 0x8FD46A, 1f)
            } else {
                renderer.rect(rect, 0x000000, 0.45f)
            }
        }
        renderer.draw()

        // Текст: заголовок, вкладки, счётчик.
        val labels = ArrayList<TextRenderer.ScreenLabel>()
        labels += TextRenderer.ScreenLabel(panel.x + 8f * s, panel.y + 7f * s, "Достижения", s * 0.9f)
        val done = tab.done
        val total = visible.size
        val counter = "Выполнено: $done / $total"
        labels += TextRenderer.ScreenLabel(
            panel.right - 8f * s - text.textWidth(counter, s * 0.7f),
            panel.y + 8f * s,
            counter,
            s * 0.7f,
            0x9FB8D0,
        )
        for ((tabIndex, rect) in tabRects.withIndex()) {
            val tabData = tabs[tabIndex]
            // «Сюжет 3/12»: видно, сколько выполнено, не открывая вкладку.
            val value = "${tabData.root.title.text} ${tabData.done}/${tabData.nodes.size}"
            labels += TextRenderer.ScreenLabel(
                rect.x + 4f * s,
                rect.y + 4f * s,
                ellipsize(text, value, rect.width - 8f * s, s * 0.5f),
                s * 0.5f,
                if (tabIndex == index) 0xFFFFFF else 0x9FB8D0,
            )
        }
        if (hovered != null) {
            val tooltipWidth = 170f * s
            val lines = wrapText(text, hovered.description.text, tooltipWidth - 10f * s, s * 0.55f)
            val status = when {
                hovered.done -> "Выполнено"
                // У достижения из нескольких шагов видно, сколько уже сделано.
                hovered.total > 1 -> "Выполнено ${hovered.progress} из ${hovered.total}"
                else -> "Не выполнено"
            }
            val tooltipHeight = (20f + lines.size * 10f + 12f) * s
            val tooltipX = (mouseX.toFloat() + 10f * s).coerceAtMost(width - tooltipWidth - 4f * s)
            val tooltipY = (mouseY.toFloat() + 8f * s)
                .coerceAtMost(height - tooltipHeight - 4f * s)
                .coerceAtLeast(4f * s)
            val tip = HudRect(tooltipX, tooltipY, tooltipWidth, tooltipHeight)
            renderer.begin()
            renderer.rect(tip, 0x0A0F16, 0.97f)
            renderer.rect(tip.x, tip.y, 2f * s, tip.height, if (hovered.done) 0x8FD46A else 0x5A6570, 1f)
            renderer.draw()

            var penX = tip.x + 6f * s
            for (run in hovered.title.runs) {
                labels += TextRenderer.ScreenLabel(penX, tip.y + 5f * s, run.text, s * 0.7f, run.color)
                penX += text.textWidth(run.text, s * 0.7f)
            }
            for ((lineIndex, line) in lines.withIndex()) {
                labels += TextRenderer.ScreenLabel(
                    tip.x + 6f * s,
                    tip.y + (18f + lineIndex * 10f) * s,
                    line,
                    s * 0.55f,
                    0x9FB8D0,
                )
            }
            labels += TextRenderer.ScreenLabel(
                tip.x + 6f * s,
                tip.bottom - 11f * s,
                status,
                s * 0.55f,
                if (hovered.done) 0x8FD46A else 0x8090A0,
            )
        }
        text.drawScreen(labels)
        return tabRects
    }

    private fun ellipsize(text: TextRenderer, value: String, maxWidth: Float, scale: Float): String {
        if (text.textWidth(value, scale) <= maxWidth) return value
        var cut = value
        while (cut.isNotEmpty() && text.textWidth("$cut…", scale) > maxWidth) cut = cut.dropLast(1)
        return "$cut…"
    }

    private fun wrapText(text: TextRenderer, value: String, maxWidth: Float, scale: Float): List<String> {
        val result = ArrayList<String>()
        var line = StringBuilder()
        for (word in value.split(' ')) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (text.textWidth(candidate, scale) <= maxWidth) {
                line = StringBuilder(candidate)
            } else {
                if (line.isNotEmpty()) result += line.toString()
                line = StringBuilder(word)
            }
        }
        if (line.isNotEmpty()) result += line.toString()
        return result.take(5)
    }

    /** Меню паузы: затемнение, заголовок, кнопки и настройки; их прямоугольники нужны клику. */
    fun drawPauseMenu(
        fov: Float,
        volume: Int,
        sensitivityPercent: Int,
        selected: Int,
        viewDistance: Int,
        musicVolumePercent: Int = 50,
        blocksVolumePercent: Int = 100,
        entitiesVolumePercent: Int = 100,
        ambientVolumePercent: Int = 100,
        subtitles: Boolean = true,
        linksAvailable: Boolean = false,
    ): List<HudRect> {
        val s = HudLayout.scale(height).toFloat()
        renderer.begin()
        renderer.rect(0f, 0f, width.toFloat(), height.toFloat(), 0x101018, 0.55f)
        val buttonWidth = 220f * s
        val buttonHeight = 18f * s
        val firstX = (width - buttonWidth) / 2f
        val firstY = height * 0.42f
        val resume = HudRect(firstX, firstY, buttonWidth, buttonHeight)
        val quit = HudRect(firstX, firstY + 26f * s, buttonWidth, buttonHeight)
        // Ссылки сервера — над «Продолжить»: так строки настроек остаются на своих местах.
        val links = if (linksAvailable) {
            HudRect(firstX, firstY - 26f * s, buttonWidth, buttonHeight)
        } else {
            null
        }
        renderer.rect(resume, 0x2A2A2A, 0.92f)
        renderer.rect(quit, 0x2A2A2A, 0.92f)
        if (links != null) renderer.rect(links, 0x2A2A2A, 0.92f)
        renderer.draw()
        val labels = ArrayList<TextRenderer.ScreenLabel>()
        labels += TextRenderer.ScreenLabel(
            (width - (text?.textWidth("Пауза", s * 2f) ?: 0f)) / 2f,
            height * 0.30f,
            "Пауза",
            s * 2f,
        )
        labels += TextRenderer.ScreenLabel(
            resume.x + (resume.width - (text?.textWidth("Продолжить", s) ?: 0f)) / 2f,
            resume.y + 5f * s,
            "Продолжить",
            s,
        )
        labels += TextRenderer.ScreenLabel(
            quit.x + (quit.width - (text?.textWidth("Выйти", s) ?: 0f)) / 2f,
            quit.y + 5f * s,
            "Выйти",
            s,
        )
        if (links != null) {
            labels += TextRenderer.ScreenLabel(
                links.x + (links.width - (text?.textWidth("Ссылки сервера", s) ?: 0f)) / 2f,
                links.y + 5f * s,
                "Ссылки сервера",
                s,
            )
        }
        val settings = listOf(
            "Обзор: ${fov.toInt()}°  (1)",
            "Громкость: $volume%  (2)",
            "Чувствительность: $sensitivityPercent%  (3)",
            "Дальность: $viewDistance чанков  (4)",
            "Музыка: $musicVolumePercent%  (5)",
            "Блоки: $blocksVolumePercent%  (6)",
            "Мобы: $entitiesVolumePercent%  (7)",
            "Окружение: $ambientVolumePercent%  (8)",
            "Субтитры: ${if (subtitles) "вкл" else "выкл"}  (9)",
        )
        for ((row, value) in settings.withIndex()) {
            labels += TextRenderer.ScreenLabel(
                firstX,
                quit.y + (24f + row * 10f) * s,
                "${if (selected == row) "> " else ""}$value",
                s * 0.7f,
            )
        }
        text?.drawScreen(labels)
        return listOfNotNull(resume, quit, links)
    }

    /**
     * Экран инвентаря в экранном слое: ванильный фон `container/inventory.png` и иконки
     * в пикселях этого фона. Слоты, подписи и подсказка живут в тех же координатах.
     */
    fun drawInventoryScreen(
        inventory: Inventory,
        mouseX: Double,
        mouseY: Double,
        /** Цвета фигурки игрока из его скина; без скина — нейтральные. */
        colors: SkinColors = SkinColors.DEFAULT,
        /** Фигурка из скина: если есть, рисуется она, а не цветные прямоугольники. */
        figure: SkinFaces.Figure? = null,
    ) {
        val s = InventoryScreen.scale(height)
        val ox = InventoryScreen.originX(width, s)
        val oy = InventoryScreen.originY(height, s)
        val panel = HudRect(ox, oy, InventoryScreen.GUI_WIDTH * s, InventoryScreen.PANEL_HEIGHT * s)
        renderer.begin()
        if (!renderer.spriteSub("gui_inventory", panel, 0, 0, 176, 166)) {
            renderer.rect(panel, 0x101018, 0.85f)
        }
        // В ванильном фоне на месте модели игрока чёрный прямоугольник 49×70 единиц от (26,8)
        // до (75,78) — ровно та область, которую `InventoryScreen` отдаёт под модель.
        fun preview(x: Float, y: Float, w: Float, h: Float, color: Int) {
            renderer.rect(ox + x * s, oy + y * s, w * s, h * s, color, 1f)
        }
        preview(26f, 8f, 49f, 70f, 0x000000)     // подложка под фигурку
        if (figure != null) {
            // Фигурка из настоящего скина: передние грани частей попиксельно.
            fun part(pixels: List<SkinFaces.Pixel>, x: Float, y: Float, pixel: Float) {
                for (dot in pixels) {
                    preview(
                        x + dot.u * pixel, y + dot.v * pixel,
                        pixel, pixel, dot.color,
                    )
                }
            }
            val px = 1f
            // Фигурка центрируется в области 49×70: её середина — (50,5; 43).
            part(figure.head, 46f, 24f, px)
            part(figure.body, 46f, 36f, px)
            part(figure.armRight, 42f, 36f, px)
            part(figure.armLeft, 54f, 36f, px)
            part(figure.legRight, 46f, 50f, px)
            part(figure.legLeft, 54f, 50f, px)
        } else {
            preview(46f, 24f, 8f, 8f, colors.head)   // голова — цвет из скина
            preview(46f, 36f, 8f, 12f, colors.body)  // рубашка
            preview(42f, 36f, 4f, 12f, colors.arm)   // руки
            preview(54f, 36f, 4f, 12f, colors.arm)
            preview(46f, 50f, 4f, 12f, colors.leg)   // штаны
            preview(54f, 50f, 4f, 12f, colors.leg)
        }
        for (cell in InventoryScreen.cells) {
            val stack = inventory.menuSlot(cell.menuSlot) ?: continue
            val name = inventory.nameOf(stack) ?: continue
            val slotRect = HudRect(ox + (cell.x + 1f) * s, oy + (cell.y + 1f) * s, 16f * s, 16f * s)
            renderer.icon(slotRect, atlas.layerForItem(name), tint = ItemTint.of(stack, potionColor))
            drawGlint(slotRect, stack)
            // Полоска износа: в ванили она есть у любого повреждённого предмета в инвентаре.
            drawWear(slotRect, stack, s)
        }
        // Выбранный слот хотбара обводится белой рамкой, как в игре.
        InventoryScreen.cells.firstOrNull {
            InventoryScreen.isSelectedHotbarSlot(it.menuSlot, inventory.selected)
        }?.let { cell ->
            val x = ox + (cell.x + 1f) * s
            val y = oy + (cell.y + 1f) * s
            val size = 16f * s
            renderer.rect(x, y, size, 2f * s, 0xFFFFFF, 0.9f)
            renderer.rect(x, y + size - 2f * s, size, 2f * s, 0xFFFFFF, 0.9f)
            renderer.rect(x, y, 2f * s, size, 0xFFFFFF, 0.9f)
            renderer.rect(x + size - 2f * s, y, 2f * s, size, 0xFFFFFF, 0.9f)
        }
        val carried = inventory.nameOf(inventory.carriedOrNull())
        if (carried != null) {
            renderer.icon(
                HudRect(mouseX.toFloat() - 8f * s, mouseY.toFloat() - 8f * s, 16f * s, 16f * s),
                atlas.layerForItem(carried),
            )
        }
        renderer.draw()
        drawInventoryOverlay(inventory, mouseX, mouseY)
    }

    /**
     * Прямоугольники кнопок последнего нарисованного меню.
     *
     * Клик приходит уже после отрисовки, поэтому экран запоминает, куда попал бы клик:
     * три кнопки зачарования и поле имени в наковальне.
     */
    var containerButtons: List<HudRect> = emptyList()
        private set

    /** Поле имени наковальни (куда кликать, чтобы печатать). */
    var anvilField: HudRect? = null
        private set

    /** Прямоугольники видов счётчиков на экране статистики: номер вида и его строка. */
    var statisticsCategories: List<Pair<Int, HudRect>> = emptyList()
        private set

    /**
     * Имя зачарования по номеру: реестр приходит при входе, экран его просто спрашивает.
     *
     * Без этого в подсказке стояло «Зачарования: 3», а не «Острота III».
     */
    var enchantmentName: (Int) -> String? = { null }

    /** Имена узоров и материалов отделки брони: из реестров `trim_pattern`/`trim_material`. */
    var trimPatternName: (Int) -> String? = { null }
    var trimMaterialName: (Int) -> String? = { null }

    /** Название песни пластинки по номеру из реестра `jukebox_song`. */
    var songName: (Int) -> String? = { null }

    /** Имя эффекта по номеру: из таблицы `data/effects-777.tsv`. */
    var effectName: (Int) -> String? = { null }

    /** Масштаб карты по номеру: для подсказки предмета. */
    var mapScaleLookup: (Int) -> Int? = { null }

    /** Цвет зелья по номеру: из реестров `potion` и `mob_effect`. */
    var potionColor: (Int) -> Int? = { null }

    /** Имя вида существа: для ведра с рыбой и улья с пчёлами. */
    var entityName: (Int) -> String? = { null }

    /** Прямоугольники строк списка сделок у жителя: индекс строки — номер сделки. */
    var tradeRows: List<Pair<Int, HudRect>> = emptyList()
        private set

    /** Экран контейнера: фон своего меню, слоты и подписи в экранном слое. */
    fun drawContainerScreen(
        container: OpenContainer,
        inventory: Inventory,
        mouseX: Double,
        mouseY: Double,
        /** Что набрано в поле имени наковальни (пусто — показываем имя предмета). */
        anvilText: String = "",
        /** Сделки жителя: список слева рисуется только по ним. */
        trades: mcplus.net.Trades? = null,
        /** Выбранная сделка (её предметы лежат в слотах входа). */
        selectedTrade: Int = -1,
        /** С какой сделки начинается видимый список: у жителя видно семь строк. */
        tradeScroll: Int = 0,
        /** Номер предмета → имя для иконок в списке сделок. */
        itemName: ((Int) -> String)? = null,
    ) {
        val layout = ContainerScreen.layout(container)
        val s = ContainerScreen.scale(height)
        val ox = ContainerScreen.originX(width, layout, s)
        val oy = ContainerScreen.originY(height, layout.panelHeight, s)
        val panel = HudRect(ox, oy, layout.width * s, layout.panelHeight * s)
        renderer.begin()
        if (!renderer.spriteSub(layout.background, panel, 0, 0, layout.width, layout.panelHeight)) {
            renderer.rect(panel, 0x101018, 0.85f)
        }
        // Список сделок жителя: семь строк по 20 пикселей, начиная с (5, 16).
        tradeRows = emptyList()
        if (container.type == "merchant" && trades != null) {
            val rows = ArrayList<Pair<Int, HudRect>>(TRADE_ROWS)
            for (row in 0 until TRADE_ROWS) {
                val index = tradeScroll + row
                val offer = trades.offers.getOrNull(index) ?: break
                val rect = HudRect(ox + 5f * s, oy + (16f + row * 20f) * s, 88f * s, 20f * s)
                rows += index to rect
                val tint = when {
                    index == selectedTrade -> 0x6A5ACD
                    offer.remaining == 0 -> 0x402020
                    else -> 0x202028
                }
                renderer.rect(rect, tint, 0.35f)
            }
            tradeRows = rows
        }
        // У наковальни в текстуре красное поле имени: рисуем поверх тёмное, как EditBox.
        anvilField = null
        if (container.type == "anvil") {
            renderer.rect(ox + 58f * s, oy + 20f * s, 112f * s, 16f * s, 0x202020, 0.95f)
            anvilField = HudRect(ox + 58f * s, oy + 20f * s, 112f * s, 16f * s)
        }
        // Зачарование: три кнопки, по одной на строку цены. Клик по ним уходит на сервер.
        containerButtons = if (container.type == "enchantment") {
            (0 until 3).map { index ->
                val rect = HudRect(ox + 10f * s, oy + (7f + index * 18f) * s, 98f * s, 16f * s)
                val cost = container.dataValue(index) ?: 0
                val tint = if (cost > 0) 0x3A2E5A else 0x202020
                renderer.rect(rect.x, rect.y, rect.width, rect.height, tint, 0.55f)
                rect
            }
        } else {
            emptyList()
        }
        // Печь: пламя и стрелка плавки по данным меню (0/1 — горение, 2/3 — плавка).
        if (container.type in MenuLayout.FURNACES) {
            val burn = container.dataValue(0) ?: 0
            val burnTotal = (container.dataValue(1) ?: 0).coerceAtLeast(1)
            if (burn > 0) {
                val height = 14f * (burn.toFloat() / burnTotal).coerceIn(0f, 1f)
                renderer.rect(ox + 56f * s, oy + (36f + 14f - height) * s, 14f * s, height * s, 0xFF8A1E, 0.9f)
            }
            val cook = container.dataValue(2) ?: 0
            val cookTotal = (container.dataValue(3) ?: 0).coerceAtLeast(1)
            if (cook > 0) {
                val width = 24f * (cook.toFloat() / cookTotal).coerceIn(0f, 1f)
                renderer.rect(ox + 79f * s, oy + 35f * s, width * s, 16f * s, 0xFFFFFF, 0.5f)
            }
        }
        // Варка: пузырьки снизу вверх и полоска топлива (данные 0 и 1 меню зельеварения).
        if (container.type == "brewing_stand") {
            val brew = container.dataValue(0) ?: 0
            if (brew > 0) {
                val filled = ContainerProgress.brewFraction(brew)
                renderer.rect(
                    ox + 79f * s, oy + (44f - 14f * filled) * s, 10f * s, 14f * filled * s,
                    0x8ED4FF, 0.85f,
                )
            }
            val fuel = ContainerProgress.fuelFraction(container.dataValue(1) ?: 0)
            if (fuel > 0f) {
                renderer.rect(
                    ox + 17f * s, oy + (44f - 14f * fuel) * s, 14f * s, 14f * fuel * s,
                    0xFFB020, 0.85f,
                )
            }
        }
        for (cell in ContainerScreen.cells(container)) {
            val stack = container.slot(cell.menuSlot) ?: continue
            val name = inventory.nameOf(stack) ?: continue
            val slotRect = HudRect(ox + (cell.x + 1f) * s, oy + (cell.y + 1f) * s, 16f * s, 16f * s)
            renderer.icon(slotRect, atlas.layerForItem(name), tint = ItemTint.of(stack, potionColor))
            drawGlint(slotRect, stack)
            drawWear(slotRect, stack, s)
        }
        // Выбранный слот хотбара в инвентаре игрока внутри контейнера — тоже с рамкой.
        val hotbarCell = ContainerScreen.cells(container).firstOrNull {
            it.menuSlot == container.playerStart + 27 + inventory.selected.coerceIn(0, 8)
        }
        if (hotbarCell != null) {
            val x = ox + (hotbarCell.x + 1f) * s
            val y = oy + (hotbarCell.y + 1f) * s
            val size = 16f * s
            renderer.rect(x, y, size, 2f * s, 0xFFFFFF, 0.9f)
            renderer.rect(x, y + size - 2f * s, size, 2f * s, 0xFFFFFF, 0.9f)
            renderer.rect(x, y, 2f * s, size, 0xFFFFFF, 0.9f)
            renderer.rect(x + size - 2f * s, y, 2f * s, size, 0xFFFFFF, 0.9f)
        }
        // Сделка в строке списка: что платим (до двух стеков) и что получаем.
        if (tradeRows.isNotEmpty() && itemName != null) {
            for ((index, rect) in tradeRows) {
                val offer = trades?.offers?.getOrNull(index) ?: continue
                // Цена без числа бессмысленна: на иконках в строке сделки пишем количество.
                val counts = ArrayList<TextRenderer.ScreenLabel>(3)
                fun icon(column: Int, itemId: Int, count: Int) {
                    if (itemId < 0) return
                    val name = itemName.invoke(itemId)
                    val cell = HudRect(rect.x + column * 20f * s + 2f * s, rect.y + 2f * s, 16f * s, 16f * s)
                    renderer.icon(cell, atlas.layerForItem(name))
                    if (count > 1) {
                        val value = count.toString()
                        val width = text?.textWidth(value, s * 0.7f) ?: 0f
                        counts += TextRenderer.ScreenLabel(
                            cell.x + cell.width - width - 1f * s,
                            cell.y + cell.height - 6f * s,
                            value,
                            s * 0.7f,
                            0xFFFFFF,
                        )
                    }
                }
                icon(0, offer.costA.itemId, offer.costA.count)
                offer.costB?.let { icon(1, it.itemId, it.count) }
                offer.result?.let { icon(3, it.itemId, it.count) }
                if (counts.isNotEmpty()) text?.drawScreen(counts)
            }
        }
        val carried = inventory.nameOf(container.carriedOrNull())
        if (carried != null) {
            renderer.icon(
                HudRect(mouseX.toFloat() - 8f * s, mouseY.toFloat() - 8f * s, 16f * s, 16f * s),
                atlas.layerForItem(carried),
            )
        }
        renderer.draw()
        if (container.title.isNotBlank()) {
            text?.drawScreen(
                listOf(TextRenderer.ScreenLabel(ox + 8f * s, oy + 6f * s, container.title, s * 0.8f)),
            )
        }
        // Поле имени наковальни: набранный текст или имя предмета.
        if (container.type == "anvil" && anvilText.isNotBlank()) {
            text?.drawScreen(
                listOf(TextRenderer.ScreenLabel(ox + 62f * s, oy + 25f * s, anvilText, s * 0.8f)),
            )
        }
        // Цена зачарования: три числа рядом с кнопками (данные 0…2). Ноль — кнопка пустая.
        if (container.type == "enchantment") {
            val costs = ContainerProgress.enchantCosts(
                container.dataValue(0), container.dataValue(1), container.dataValue(2),
            )
            val labels = costs.mapIndexedNotNull { index, cost ->
                if (cost <= 0) {
                    null
                } else {
                    TextRenderer.ScreenLabel(
                        ox + 20f * s, oy + (11f + index * 18f) * s, cost.toString(), s * 0.8f,
                    )
                }
            }
            if (labels.isNotEmpty()) text?.drawScreen(labels)
        }
        // Торговля: количество предметов сделки рядом с иконками и уровень торговца снизу.
        if (container.type == "merchant" && trades != null) {
            val labels = ArrayList<TextRenderer.ScreenLabel>()
            for ((index, rect) in tradeRows) {
                val offer = trades.offers.getOrNull(index) ?: continue
                val small = s * 0.7f
                labels += TextRenderer.ScreenLabel(
                    rect.x + 10f * s, rect.y + 10f * s, offer.priceA.toString(), small,
                )
                offer.priceB?.let { price ->
                    labels += TextRenderer.ScreenLabel(
                        rect.x + 30f * s, rect.y + 10f * s, price.toString(), small,
                    )
                }
                val resultCount = offer.result?.count ?: 1
                if (resultCount > 1) {
                    labels += TextRenderer.ScreenLabel(
                        rect.x + 70f * s, rect.y + 10f * s, resultCount.toString(), small,
                    )
                }
            }
            labels += TextRenderer.ScreenLabel(
                ox + 8f * s, oy + 152f * s, trades.levelName(), s * 0.7f,
            )
            if (labels.isNotEmpty()) text?.drawScreen(labels)
        }
        drawContainerOverlay(container, inventory, mouseX, mouseY)
    }

    /**
     * Подписи поверх открытого инвентаря: количество в стопке, полоска износа и подсказка
     * с названием предмета под курсором. Рисуется в экранных координатах, потому что панель
     * инвентаря живёт в мире, а цифры должны быть пиксельными.
     */
    fun drawInventoryOverlay(inventory: Inventory, mouseX: Double, mouseY: Double) {
        val text = this.text ?: return
        val labels = ArrayList<TextRenderer.ScreenLabel>()
        var hoveredLines: List<Pair<String, Int>>? = null
        var hoverX = 0f
        var hoverY = 0f

        val slotPixels = 18f * InventoryScreen.scale(height)
        val scale = slotPixels / 18f
        if (slotPixels <= 1f) return

        for (cell in InventoryScreen.cells) {
            val stack = inventory.menuSlot(cell.menuSlot) ?: continue
            if (!stack.isKnown) continue
            val (screenX, screenY) = InventoryScreen.screenPointOf(cell, width, height)
            val px = screenX.toFloat()
            val py = screenY.toFloat()
            if (stack.count > 1) {
                val label = stack.count.toString()
                labels += TextRenderer.ScreenLabel(
                    px + slotPixels * 0.5f - text.textWidth(label, scale),
                    py + slotPixels * 0.5f - 8f * scale,
                    label,
                    scale,
                )
            }
            val max = itemStats.of(stack.itemId)?.maxDamage ?: 0
            if (max > 0 && stack.damage > 0) {
                val fraction = ((max - stack.damage).toFloat() / max).coerceIn(0f, 1f)
                val barX = (px - slotPixels / 2 + 2f)
                val barY = (py + slotPixels / 2 - 4f)
                val color = when {
                    fraction > 0.5f -> 0x35C035
                    fraction > 0.25f -> 0xD0C020
                    else -> 0xD03020
                }
                renderer.begin()
                renderer.rect(barX, barY, slotPixels - 4f, 3f, 0x101010, 0.85f)
                renderer.rect(barX, barY, (slotPixels - 4f) * fraction, 3f, color, 0.95f)
                renderer.draw()
            }
            if (mouseX >= px - slotPixels / 2 && mouseX <= px + slotPixels / 2 &&
                mouseY >= py - slotPixels / 2 && mouseY <= py + slotPixels / 2
            ) {
                val name = inventory.displayNameOf(stack) ?: continue
                hoveredLines = ItemTooltip.lines(
                    stack, name, max, enchantmentName, trimPatternName, trimMaterialName,
                    songName = songName,
                    entityName = entityName,
                    effectName = effectName,
                    potionEffects = { id -> mcplus.net.PotionTable.active.effectsOf(id) },
                    mapScale = mapScaleLookup,
                )
                hoverX = mouseX.toFloat()
                hoverY = mouseY.toFloat()
                // Белая рамка вокруг слота под курсором.
                renderer.begin()
                renderer.rect(px - slotPixels / 2, py - slotPixels / 2, slotPixels, 2f, 0xFFFFFF, 0.8f)
                renderer.rect(px - slotPixels / 2, py + slotPixels / 2 - 2f, slotPixels, 2f, 0xFFFFFF, 0.8f)
                renderer.rect(px - slotPixels / 2, py - slotPixels / 2, 2f, slotPixels, 0xFFFFFF, 0.8f)
                renderer.rect(px + slotPixels / 2 - 2f, py - slotPixels / 2, 2f, slotPixels, 0xFFFFFF, 0.8f)
                renderer.draw()
            }
        }

        // Стопка на курсоре: предмет уже нарисован, не хватает количества.
        val carried = inventory.carriedOrNull()
        if (carried != null && carried.count > 1) {
            labels += TextRenderer.ScreenLabel(
                (mouseX + 6).toFloat(), (mouseY + 4).toFloat(),
                carried.count.toString(), scale,
            )
        }

        if (labels.isNotEmpty()) text.drawScreen(labels)
        hoveredLines?.let { drawTooltip(it, hoverX, hoverY) }
    }

    /** То же поверх экрана контейнера: счётчики, износ и подсказка. */
    fun drawContainerOverlay(
        container: mcplus.net.OpenContainer,
        inventory: Inventory,
        mouseX: Double,
        mouseY: Double,
    ) {
        val text = this.text ?: return
        val cells = ContainerScreen.cells(container)
        if (cells.size < 2) return
        val slotPixels = 18f * ContainerScreen.scale(height)
        val scale = slotPixels / 18f
        if (slotPixels <= 1f) return
        val labels = ArrayList<TextRenderer.ScreenLabel>()
        var hoveredLines: List<Pair<String, Int>>? = null
        var hoverX = 0f
        var hoverY = 0f

        for (cell in cells) {
            val stack = container.slot(cell.menuSlot) ?: continue
            if (!stack.isKnown) continue
            val (screenX, screenY) = ContainerScreen.screenPointOf(container, cell, width, height)
            val px = screenX.toFloat()
            val py = screenY.toFloat()
            if (stack.count > 1) {
                val label = stack.count.toString()
                labels += TextRenderer.ScreenLabel(
                    px + slotPixels * 0.5f - text.textWidth(label, scale),
                    py + slotPixels * 0.5f - 8f * scale,
                    label, scale,
                )
            }
            val max = itemStats.of(stack.itemId)?.maxDamage ?: 0
            if (max > 0 && stack.damage > 0) {
                val fraction = ((max - stack.damage).toFloat() / max).coerceIn(0f, 1f)
                val color = when {
                    fraction > 0.5f -> 0x35C035
                    fraction > 0.25f -> 0xD0C020
                    else -> 0xD03020
                }
                renderer.begin()
                renderer.rect(px - slotPixels / 2 + 2f, py + slotPixels / 2 - 4f, slotPixels - 4f, 3f, 0x101010, 0.85f)
                renderer.rect(px - slotPixels / 2 + 2f, py + slotPixels / 2 - 4f, (slotPixels - 4f) * fraction, 3f, color, 0.95f)
                renderer.draw()
            }
            if (mouseX >= px - slotPixels / 2 && mouseX <= px + slotPixels / 2 &&
                mouseY >= py - slotPixels / 2 && mouseY <= py + slotPixels / 2
            ) {
                val name = inventory.displayNameOf(stack) ?: continue
                hoveredLines = ItemTooltip.lines(
                    stack, name, max, enchantmentName, trimPatternName, trimMaterialName,
                    songName = songName,
                    entityName = entityName,
                    effectName = effectName,
                    potionEffects = { id -> mcplus.net.PotionTable.active.effectsOf(id) },
                )
                hoverX = mouseX.toFloat()
                hoverY = mouseY.toFloat()
                // Рамка слота под курсором.
                renderer.begin()
                renderer.rect(px - slotPixels / 2, py - slotPixels / 2, slotPixels, 2f, 0xFFFFFF, 0.8f)
                renderer.rect(px - slotPixels / 2, py + slotPixels / 2 - 2f, slotPixels, 2f, 0xFFFFFF, 0.8f)
                renderer.rect(px - slotPixels / 2, py - slotPixels / 2, 2f, slotPixels, 0xFFFFFF, 0.8f)
                renderer.rect(px + slotPixels / 2 - 2f, py - slotPixels / 2, 2f, slotPixels, 0xFFFFFF, 0.8f)
                renderer.draw()
            }
        }
        if (labels.isNotEmpty()) text.drawScreen(labels)
        hoveredLines?.let { drawTooltip(it, hoverX, hoverY) }
    }

    /** Подсказка с названием предмета рядом с курсором, с зажимом по краям экрана. */
    fun drawTooltip(value: String, mouseX: Float, mouseY: Float) {
        drawTooltip(listOf(value to 0xFFFFFF), mouseX, mouseY)
    }

    /**
     * Подсказка в несколько строк: имя своим цветом, описание и метка зачарования.
     *
     * Панель растягивается по самой длинной строке, поэтому длинное описание не вылезает
     * за неё.
     */
    fun drawTooltip(lines: List<Pair<String, Int>>, mouseX: Float, mouseY: Float) {
        val text = this.text ?: return
        if (lines.isEmpty()) return
        val scale = 2f
        val textWidth = lines.maxOf { text.textWidth(it.first, scale) }
        val textHeight = 9f * scale
        val total = textHeight * lines.size + 1f * (lines.size - 1)
        var left = mouseX + 8f
        var top = mouseY + 8f
        if (left + textWidth + 6f > width) left = mouseX - textWidth - 10f
        if (top + total + 4f > height) top = mouseY - total - 8f
        renderer.begin()
        renderer.rect(left - 3f, top - 2f, textWidth + 6f, total + 4f, 0x100010, 0.9f)
        renderer.draw()
        text.drawScreen(
            lines.mapIndexed { index, (value, color) ->
                TextRenderer.ScreenLabel(left, top + index * (textHeight + 1f), value, scale, color)
            },
        )
    }

    /**
     * Полоса локаторов (`waypoint`, 0x8D): метки на компасе сверху.
     *
     * [markers] приходят уже с пеленгом: 0 — прямо по курсу, ±π — позади. Ваниль
     * складывает метки в узкую полосу над хотбаром; мы рисуем ту же идею отрезком
     * и цветными засечками, потому что спрайтов локатора у нас нет.
     */
    fun drawLocatorBar(markers: List<LocatorMarker>) {
        if (markers.isEmpty()) return
        val s = HudLayout.scale(height).toFloat()
        val barWidth = 220f * s
        val left = (width - barWidth) / 2f
        val y = height * 0.055f
        renderer.begin()
        renderer.rect(left, y, barWidth, 2f * s, 0xFFFFFF, 0.30f)
        // Центр — направление взгляда.
        renderer.rect(left + barWidth / 2f - 1f * s, y - 2f * s, 2f * s, 6f * s, 0xFFFFFF, 0.55f)
        for (marker in markers) {
            val fraction = (marker.bearing / Math.PI.toFloat() + 1f) / 2f
            val x = left + barWidth * fraction.coerceIn(0f, 1f)
            renderer.rect(x - 1.5f * s, y - 3f * s, 3f * s, 8f * s, marker.color, 0.95f)
        }
        renderer.draw()
        val labels = markers.take(3).map { marker ->
            val fraction = (marker.bearing / Math.PI.toFloat() + 1f) / 2f
            TextRenderer.ScreenLabel(
                left + barWidth * fraction.coerceIn(0f, 1f) - 6f * s,
                y + 5f * s,
                "%.0f".format(marker.distance),
                s * 0.6f,
                marker.color,
            )
        }
        text?.drawScreen(labels)
    }

    /**
     * Экран ссылок сервера (`server_links`) и данных отчёта (`custom_report_details`).
     *
     * Ваниль открывает его из меню паузы; строки отчёта показываются под ссылками.
     */
    fun drawServerLinksScreen(
        links: List<Pair<String, String>>,
        details: List<Pair<String, String>>,
    ) {
        val s = HudLayout.scale(height).toFloat()
        renderer.begin()
        renderer.rect(0f, 0f, width.toFloat(), height.toFloat(), 0x101018, 0.72f)
        val panel = HudRect(width * 0.10f, height * 0.10f, width * 0.80f, height * 0.80f)
        renderer.rect(panel, 0x1C1C24, 0.95f)
        renderer.draw()

        val labels = ArrayList<TextRenderer.ScreenLabel>()
        labels += TextRenderer.ScreenLabel(
            panel.x + 10f * s,
            panel.y + 10f * s,
            "Ссылки сервера",
            s * 1.2f,
            0xFFFFFF,
        )
        var y = panel.y + 34f * s
        for ((name, url) in links) {
            labels += TextRenderer.ScreenLabel(panel.x + 12f * s, y, name, s, 0xFFD966)
            y += 11f * s
            labels += TextRenderer.ScreenLabel(panel.x + 20f * s, y, url, s * 0.8f, 0x9FC3E8)
            y += 13f * s
            if (y > panel.bottom - 26f * s) break
        }
        if (links.isEmpty()) {
            labels += TextRenderer.ScreenLabel(panel.x + 12f * s, y, "Сервер ссылок не прислал", s, 0x9FB8D0)
            y += 13f * s
        }
        if (details.isNotEmpty() && y < panel.bottom - 24f * s) {
            labels += TextRenderer.ScreenLabel(
                panel.x + 10f * s,
                y + 4f * s,
                "Данные отчёта о чате",
                s,
                0xFFFFFF,
            )
            y += 16f * s
            for ((key, value) in details) {
                val line = "$key: $value"
                labels += TextRenderer.ScreenLabel(
                    panel.x + 12f * s,
                    y,
                    line,
                    s * 0.8f,
                    0x9FB8D0,
                )
                y += 10f * s
                if (y > panel.bottom - 16f * s) break
            }
        }
        labels += TextRenderer.ScreenLabel(
            panel.x + 10f * s,
            panel.bottom - 16f * s,
            "Esc — закрыть",
            s * 0.8f,
            0xFFFFFFFF.toInt(),
        )
        text?.drawScreen(labels)
    }

    /**
     * Список игроков по Tab: тёмная панель по центру сверху.
     *
     * Ширина панели считается по самой длинной строке, поэтому короткие имена не растягивают
     * её на весь экран.
     */
    fun drawTabList(
        entries: List<Pair<String, Int>>,
        header: String? = null,
        footer: String? = null,
    ) {
        val text = this.text ?: return
        if (entries.isEmpty()) return
        val s = HudLayout.scale(height).toFloat()
        val lines = ArrayList<Pair<String, Int>>()
        if (!header.isNullOrBlank()) lines += header to 0xFFFFFF
        lines += "Игроки: ${entries.size}" to 0xFFFFFF
        lines += entries
        if (!footer.isNullOrBlank()) lines += footer to 0xFFFFFF
        var y = height * 0.08f

        for ((line, color) in lines) {
            val lineWidth = text.textWidth(line, s)
            renderer.begin()
            renderer.rect((width - lineWidth) / 2f - 3f * s, y - 2f * s, lineWidth + 6f * s, 10f * s, 0x000000, 0.45f)
            renderer.draw()
            text.drawScreen(
                listOf(TextRenderer.ScreenLabel((width - lineWidth) / 2f, y, line, s, color)),
            )
            y += 10f * s
        }
    }



    /** Красная вспышка при получении урона: [alpha] гаснет за доли секунды. */
    fun drawDamageFlash(alpha: Float) {
        if (alpha <= 0.01f) return
        renderer.begin()
        renderer.rect(0f, 0f, width.toFloat(), height.toFloat(), 0xFF0000, alpha * 0.35f)
        renderer.draw()
    }

    /** Индикатор перезарядки удара под прицелом: заполняется от 0 до 1. */
    fun drawAttackIndicator(fraction: Float) {
        if (fraction >= 1f) return
        val s = HudLayout.scale(height).toFloat()
        val widthPx = 20f * s
        val x = width / 2f - widthPx / 2f
        val y = height / 2f + 10f * s
        renderer.begin()
        renderer.rect(x, y, widthPx, 2f * s, 0x101010, 0.7f)
        renderer.rect(x, y, widthPx * fraction.coerceIn(0f, 1f), 2f * s, 0xFFFFFF, 0.9f)
        renderer.draw()
    }

    /** Белая вспышка молнии. */
    fun drawLightning(alpha: Float) {
        if (alpha <= 0.01f) return
        renderer.begin()
        renderer.rect(0f, 0f, width.toFloat(), height.toFloat(), 0xFFFFFF, alpha * 0.5f)
        renderer.draw()
    }

    /** Отладочные строки слева сверху (F3): кадры, координаты, чанки. */
    fun drawDebug(lines: List<String>) {
        val text = this.text ?: return
        if (lines.isEmpty()) return
        val s = HudLayout.scale(height).toFloat()
        val widest = lines.maxOf { text.textWidth(it, s) }
        renderer.begin()
        renderer.rect(2f * s, 2f * s, widest + 6f * s, lines.size * 10f * s + 4f * s, 0x000000, 0.4f)
        renderer.draw()
        text.drawScreen(lines.mapIndexed { index, line ->
            TextRenderer.ScreenLabel(4f * s, 4f * s + index * 10f * s, line, s)
        })
    }

    /**
     * Строки чата слева над хотбаром: последние [CHAT_LINES] штук, свежие — снизу.
     *
     * Как в ванили, старые сообщения гаснут: полностью видны 8 секунд, за следующие две
     * исчезают. Каждая строка рисуется своим проходом, потому что у неё своя прозрачность.
     */
    fun drawChat(lines: List<ChatLine>, nowNanos: Long, scroll: Int = 0) {
        val text = this.text ?: return
        if (lines.isEmpty()) return
        val s = HudLayout.scale(height).toFloat()
        val bar = HudLayout.hotbar(width, height)
        val maxWidth = minOf(width * 0.6f, 400f * s)
        var y = bar.y - 30f * s
        var drawn = 0
        val visible = if (scroll <= 0) lines else lines.dropLast(scroll.coerceAtMost(lines.size))

        for (line in visible.takeLast(CHAT_LINES).asReversed()) {
            if (drawn++ >= CHAT_LINES) break
            val alpha = chatAlpha(line.atNanos, nowNanos)
            if (alpha <= 0.01f) continue
            val wrapped = wrapStyled(styledChars(line), maxWidth, s).asReversed()
            for (runs in wrapped) {
                val lineWidth = runs.sumOf { text.textWidth(it.text, s).toDouble() }.toFloat()
                renderer.begin()
                renderer.rect(bar.x - 2f * s, y - s, lineWidth + 6f * s, 10f * s, 0x000000, 0.32f * alpha)
                renderer.draw()
                var pen = bar.x
                val labels = ArrayList<TextRenderer.ScreenLabel>(runs.size)
                for (run in runs) {
                    labels += TextRenderer.ScreenLabel(pen, y, run.text, s, run.color)
                    pen += text.textWidth(run.text, s)
                }
                text.drawScreen(labels, alpha = alpha)
                y -= 10f * s
                if (y < 0f) return
            }
        }
    }

    /** Символы строки чата вместе с их цветом; без кусков — всё белое. */
    private fun styledChars(line: ChatLine): List<Pair<Char, Int>> {
        if (line.runs.isEmpty()) return line.text.map { it to 0xFFFFFF }
        return line.runs.flatMap { run -> run.text.map { it to run.color } }
    }

    /**
     * Перенос цветной строки по словам: ширина считается по символам, а цвет едет вместе
     * с буквой, поэтому куски одного цвета склеиваются обратно уже на готовой строке.
     */
    private fun wrapStyled(
        chars: List<Pair<Char, Int>>,
        maxWidth: Float,
        scale: Float,
    ): List<List<StyledRun>> {
        val text = this.text ?: return listOf(chars.toRuns())
        val lines = ArrayList<List<StyledRun>>()
        var current = ArrayList<Pair<Char, Int>>()
        var lastSpace = -1
        for (entry in chars) {
            current += entry
            if (entry.first == ' ') lastSpace = current.size - 1
            if (current.size > 1 && text.textWidth(current.joinToString("") { it.first.toString() }, scale) > maxWidth) {
                val breakAt = if (lastSpace > 0) lastSpace else current.size - 1
                if (breakAt > 0) lines += current.subList(0, breakAt).toRuns()
                val tailStart = if (lastSpace > 0) breakAt + 1 else breakAt
                current = ArrayList(current.subList(minOf(tailStart, current.size), current.size))
                lastSpace = current.indexOfLast { it.first == ' ' }
            }
        }
        if (current.isNotEmpty()) lines += current.toRuns()
        return lines
    }

    /** Склеивает соседние символы одного цвета обратно в куски. */
    private fun List<Pair<Char, Int>>.toRuns(): List<StyledRun> {
        val runs = ArrayList<StyledRun>()
        val current = StringBuilder()
        var color = 0xFFFFFF
        for ((char, charColor) in this) {
            if (current.isNotEmpty() && charColor != color) {
                runs += StyledRun(current.toString(), color)
                current.clear()
            }
            color = charColor
            current.append(char)
        }
        if (current.isNotEmpty()) runs += StyledRun(current.toString(), color)
        return runs
    }

    /** Строка ввода чата: тёмная полоса внизу экрана и текст с курсором. */
    fun drawChatInput(value: String) {
        val s = HudLayout.scale(height).toFloat()
        val y = height - 13f * s
        renderer.begin()
        renderer.rect(2f * s, y, width - 4f * s, 11f * s, 0x000000, 0.6f)
        renderer.draw()
        text?.drawScreen(listOf(TextRenderer.ScreenLabel(4f * s, y + 2f * s, "$value|", s)))
    }

    private fun chatAlpha(atNanos: Long, nowNanos: Long): Float {
        val age = (nowNanos - atNanos) / 1_000_000_000.0
        return when {
            age < CHAT_VISIBLE_SECONDS -> 1f
            age > CHAT_VISIBLE_SECONDS + CHAT_FADE_SECONDS -> 0f
            else -> ((CHAT_VISIBLE_SECONDS + CHAT_FADE_SECONDS - age) / CHAT_FADE_SECONDS).toFloat()
        }
    }

    private fun drawHotbar(inventory: Inventory?, s: Float, cooldowns: Map<Int, Float> = emptyMap()) {
        val bar = HudLayout.hotbar(width, height)
        if (!renderer.sprite("hotbar", bar)) {
            renderer.rect(bar, 0x101010, 0.55f)
            renderer.rect(bar.x, bar.y, bar.width, s, 0xFFFFFF, 0.12f)
        }

        val selected = inventory?.selected ?: 0
        val selection = HudLayout.selection(width, height, selected)
        if (!renderer.sprite("hotbar_selection", selection)) {
            renderer.rect(selection, 0xFFFFFF, 0.22f)
        }

        if (inventory == null) return
        for (slot in 0 until 9) {
            val stack = inventory.menuSlot(inventory.hotbarMenuSlot(slot)) ?: continue
            val name = inventory.nameOf(stack) ?: continue
            val cell = HudLayout.hotbarSlot(slot, width, height)
            val size = 16f * s
            val slotRect = HudRect(cell.centreX - size / 2f, cell.centreY - size / 2f, size, size)
            renderer.icon(slotRect, atlas.layerForItem(name), tint = ItemTint.of(stack, potionColor))
            drawGlint(slotRect, stack)
            // Полоска прочности прямо в хотбаре: видно, когда инструмент почти сломан,
            // не открывая инвентарь.
            drawWear(slotRect, stack, s)
            // Перезарядка предмета: затемнение сверху вниз, как в ванили.
            val cooldown = cooldowns[slot] ?: 0f
            if (cooldown > 0f) {
                renderer.rect(
                    slotRect.x, slotRect.y,
                    slotRect.width, slotRect.height * cooldown.coerceIn(0f, 1f),
                    0x000000, 0.55f,
                )
            }
        }
    }

    /** Полоска износа под иконкой: зелёная, жёлтая, красная — как в игре. */
    private fun drawWear(rect: HudRect, stack: Inventory.Stack, s: Float) {
        // Компонент max_damage важнее таблицы предметов: датапак мог поменять прочность.
        val max = if (stack.maxDamage > 0) stack.maxDamage else itemStats.of(stack.itemId)?.maxDamage ?: 0
        val fraction = WearBar.fraction(stack.damage, max) ?: return
        val color = WearBar.color(fraction)
        val barWidth = rect.width - 4f * s
        renderer.rect(rect.x + 2f * s, rect.y + rect.height - 4f * s, barWidth, 3f * s, 0x101010, 0.85f)
        renderer.rect(rect.x + 2f * s, rect.y + rect.height - 4f * s, barWidth * fraction, 3f * s, color, 0.95f)
    }

    /**
     * Ряд брони над сердцами.
     *
     * Очки брони считает [Inventory]: на проводе у стека только id, а очки — компонент
     * предмета по умолчанию. Каждый значок — два очка, половинка — одно, как в ванили;
     * пустых значков не рисуем, если брони нет вовсе.
     */
    /**
     * Карта в руке: 128×128 клеток цветными прямоугольниками.
     *
     * В ванили это отдельная текстура, но клеток всего 16384 — их можно нарисовать как
     * прямоугольники одним пакетом HUD, без своего шейдера и загрузки текстуры.
     */
    private fun drawHeldMap(
        mapId: Int,
        mapImage: (Int) -> mcplus.net.MapData.Image?,
        mapColor: (Byte) -> Int,
        mapDecorations: (Int) -> List<mcplus.net.MapData.Decoration>,
        demoMarkers: Boolean,
        mapScale: (Int) -> Int?,
        mapLegend: (Int) -> List<String>,
    ) {
        val image = mapImage(mapId) ?: return
        val cell = 1.6f
        val side = mcplus.net.MapData.SIZE * cell
        val left = width - side - 24f
        val top = height - side - 24f
        renderer.begin()
        renderer.rect(left - 2f, top - 2f, side + 4f, side + 4f, 0x2A1F16, 0.9f)
        for (y in 0 until mcplus.net.MapData.SIZE) {
            for (x in 0 until mcplus.net.MapData.SIZE) {
                val packed = image.byteAt(x, y)
                if (packed.toInt() == 0) continue
                renderer.rect(
                    left + x * cell, top + y * cell, cell, cell,
                    mapColor(packed), 1f,
                )
            }
        }
        // Значки: рамки, метки игроков. В ванили у каждого своя картинка, у нас — точки.
        // Для проверки отрисовки без серверных меток (--map) добавляем две свои.
        val markers = mapDecorations(mapId).toMutableList()
        if (demoMarkers) {
            markers += mcplus.net.MapData.Decoration(0, 64, 64, 3, null)
            markers += mcplus.net.MapData.Decoration(1, 70, 60, 0, "Дом")
        }
        for (marker in markers) {
            val cx = left + marker.x * cell
            val cy = top + marker.y * cell
            // Ванильный значок: у каждой метки своя картинка 8×8, у игрока она ещё и
            // повёрнута по направлению взгляда (шаг 22,5°). Нет картинки — рисуем точку.
            val iconSize = 8f
            val sprite = MapIcons.spriteKey(marker.typeId)
            val drawn = sprite != null && renderer.spriteRotated(
                sprite, cx, cy, iconSize, marker.rotation * 22.5f,
            )
            if (!drawn) {
                val dot = 3f
                // Носик стрелки: у метки игрока он показывает направление, у остальных не нужен.
                if (marker.typeId == 0) {
                    val (dx, dy) = marker.noseOffset()
                    renderer.rect(cx + dx * cell - 1.5f, cy + dy * cell - 1.5f, 3f, 3f, 0x101010, 0.9f)
                    renderer.rect(cx + dx * cell - 1f, cy + dy * cell - 1f, 2f, 2f, marker.color(), 1f)
                }
                renderer.rect(cx - dot / 2f - 1f, cy - dot / 2f - 1f, dot + 2f, dot + 2f, 0x101010, 0.9f)
                renderer.rect(cx - dot / 2f, cy - dot / 2f, dot, dot, marker.color(), 1f)
            }
        }
        renderer.draw()
        // Подпись под картой: масштаб и названия значков, как в ванили в подсказке карты.
        // Легенда — из тех значков, что реально нарисованы (включая пробные).
        val legend = markers.mapNotNull { it.label?.takeIf { text -> text.isNotBlank() } }.distinct()
        val labels = MapFrame.caption(mapScale(mapId), legend)
        if (labels.isNotEmpty() && text != null) {
            val lines = labels.mapIndexed { index, line ->
                TextRenderer.ScreenLabel(
                    left, top + side + 4f + index * 9f, line, 0.8f, 0xE8D8B0,
                )
            }
            text.drawScreen(lines)
        }
    }

    private fun drawArmour(points: Int) {
        if (points <= 0) return
        for (index in 0 until HudLayout.HEARTS) {
            val rect = HudLayout.armour(index, width, height)
            if (!renderer.sprite("armor_empty", rect)) {
                renderer.rect(rect, 0x1A1A1A, 0.85f)
            }
            val value = points - index * 2
            when {
                value >= 2 -> if (!renderer.sprite("armor_full", rect)) {
                    renderer.rect(rect, 0xC8C8C8, 0.95f)
                }

                value >= 1 -> if (!renderer.sprite("armor_half", rect)) {
                    renderer.rect(rect, 0xC8C8C8, 0.95f)
                }
            }
        }
    }

    private fun drawHearts(vitals: Vitals) {
        for (index in 0 until HudLayout.HEARTS) {
            val rect = HudLayout.heart(index, width, height)
            if (!renderer.sprite("heart_container", rect)) {
                renderer.rect(rect, 0x2A0A0A, 0.85f)
            }
            val value = vitals.health - index * 2f
            when {
                value >= 2f -> if (!renderer.sprite("heart_full", rect)) {
                    renderer.rect(rect, 0xE01818, 0.95f)
                }

                value >= 1f -> if (!renderer.sprite("heart_half", rect)) {
                    renderer.rect(rect, 0xE01818, 0.95f)
                }
            }
        }
    }

    /**
     * Блеск зачарования вокруг иконки.
     *
     * В игре по зачарованному предмету бежит сиреневый блик отдельным слоем
     * `enchanted_glint_item`. У нас блика нет, а заливка всего слота выглядела бы как
     * подсветка выбранного слота, поэтому зачарованный предмет получает сиреневую рамку
     * и уголок: отличить его от обычного можно с одного взгляда.
     */
    private fun drawGlint(rect: HudRect, stack: Inventory.Stack) {
        if (stack.enchantments.isEmpty() && stack.glintOverride != true) return
        val line = 1.5f
        renderer.rect(rect.x, rect.y, rect.width, line, 0xB060FF, 0.85f)
        renderer.rect(rect.x, rect.y + rect.height - line, rect.width, line, 0xB060FF, 0.85f)
        renderer.rect(rect.x, rect.y, line, rect.height, 0xB060FF, 0.85f)
        renderer.rect(rect.x + rect.width - line, rect.y, line, rect.height, 0xB060FF, 0.85f)
    }

    private fun drawFood(vitals: Vitals) {
        for (index in 0 until HudLayout.HEARTS) {
            val rect = HudLayout.food(index, width, height)
            if (!renderer.sprite("food_empty", rect)) {
                renderer.rect(rect, 0x2A1A08, 0.85f)
            }
            val value = vitals.food - index * 2
            when {
                value >= 2 -> if (!renderer.sprite("food_full", rect)) {
                    renderer.rect(rect, 0xC07820, 0.95f)
                }

                value >= 1 -> if (!renderer.sprite("food_half", rect)) {
                    renderer.rect(rect, 0xC07820, 0.95f)
                }
            }
            // Насыщение: тонкая золотая полоска под иконкой еды. Числом оно в игре
            // не рисуется, но насыщение тратится первым — по полоске видно, когда еда
            // ещё «держит», а когда голод уже пошёл вниз.
            val saturationShare = (vitals.saturation / Vitals.MAX_SATURATION).coerceIn(0f, 1f)
            val iconsLit = saturationShare * HudLayout.HEARTS
            val iconShare = (iconsLit - index).coerceIn(0f, 1f)
            if (iconShare > 0f) {
                val barWidth = rect.width * iconShare
                if (barWidth > 0.5f) {
                    renderer.rect(
                        rect.x, rect.y + rect.height - 2f * HudLayout.scale(height),
                        barWidth, 2f * HudLayout.scale(height), 0xFFD24A, 0.9f,
                    )
                }
            }
        }
    }

    /**
     * Пузырьки воздуха над полосой еды.
     *
     * Полных пузырьков — по доле запаса, на границе рисуется лопающийся, остальные пустые:
     * так видно, сколько ещё можно провести под водой.
     */
    private fun drawAir(fraction: Float) {
        val filled = (fraction * HudLayout.HEARTS).toInt().coerceIn(0, HudLayout.HEARTS)
        for (index in 0 until HudLayout.HEARTS) {
            val rect = HudLayout.air(index, width, height)
            if (index < filled) {
                if (!renderer.sprite("air", rect)) renderer.rect(rect, 0x9FD8FF, 0.9f)
            } else if (index == filled && fraction > 0f) {
                if (!renderer.sprite("air_bursting", rect)) renderer.rect(rect, 0x7FB8E8, 0.9f)
            } else {
                if (!renderer.sprite("air_empty", rect)) renderer.rect(rect, 0x18283A, 0.85f)
            }
        }
    }

    private fun drawExperience(vitals: Vitals) {
        val bar = HudLayout.xpBar(width, height)
        if (!renderer.sprite("xp_background", bar)) {
            renderer.rect(bar, 0x000000, 0.55f)
        }
        val progress = vitals.xpProgress.coerceIn(0f, 1f)
        if (progress <= 0f) return
        val filled = HudRect(bar.x, bar.y, bar.width * progress, bar.height)
        if (!renderer.sprite("xp_progress", filled, uTo = progress)) {
            renderer.rect(filled, 0x80E020, 0.95f)
        }
    }

    private fun drawCrosshair(s: Float) {
        val rect = HudLayout.crosshair(width, height)
        if (renderer.sprite("crosshair", rect)) return
        // Без спрайта — две тонкие полоски крестом.
        val thickness = s
        val length = 7f * s
        renderer.rect(rect.centreX - length / 2f, rect.centreY - thickness / 2f, length, thickness, 0xFFFFFF, 0.85f)
        renderer.rect(rect.centreX - thickness / 2f, rect.centreY - length / 2f, thickness, length, 0xFFFFFF, 0.85f)
    }

    /**
     * Полоска использования предмета под прицелом: еда, зелье, лук.
     *
     * В игре видно, сколько ещё держать кнопку; без полоски непонятно, доедаем мы или
     * просто держим еду в руке.
     */
    fun drawUseProgress(fraction: Float) {
        val s = HudLayout.scale(height).toFloat()
        val crosshair = HudLayout.crosshair(width, height)
        val barWidth = 24f * s
        val barHeight = 3f * s
        val left = crosshair.centreX - barWidth / 2f
        val top = crosshair.centreY + 12f * s
        val filled = fraction.coerceIn(0f, 1f)
        renderer.begin()
        renderer.rect(left - s, top - s, barWidth + 2f * s, barHeight + 2f * s, 0x101010, 0.75f)
        if (filled > 0f) {
            renderer.rect(left, top, barWidth * filled, barHeight, 0xE8E8E8, 0.95f)
        }
        renderer.draw()
    }

    /**
     * Полосы босса: фон, заполнение по доле здоровья и имя над полосой.
     *
     * Доля округляется до целого пикселя, как `Mth.lerpDiscrete` в ванили: иначе у почти
     * пустой полосы оставался бы светящийся хвост меньше пикселя, а на 182 пикселях он
     * заметен. Без спрайтов игры полоса рисуется прямоугольниками цвета полосы.
     */
    /** Предмет в левой руке — слева от хотбара, как в ванили. */
    private fun drawOffhand(inventory: Inventory?, s: Float) {
        if (inventory == null) return
        val stack = inventory.menuSlot(45) ?: return
        val name = inventory.nameOf(stack) ?: return
        val slot = HudLayout.hotbarSlot(0, width, height)
        val rect = HudRect(slot.x - slot.width - 4f * s, slot.y, slot.width, slot.height)
        renderer.rect(rect, 0x101010, 0.55f)
        renderer.icon(rect, atlas.layerForItem(name))
        // Щит в левой руке тоже может быть зачарован или изношен.
        drawGlint(rect, stack)
        drawWear(rect, stack, s)
    }

    /** Полоска прочности под выбранным слотом: зелёная, жёлтая, красная. */
    private fun drawDurability(inventory: Inventory?, durability: Pair<Int, Int>?, s: Float) {
        if (inventory == null || durability == null) return
        val (left, max) = durability
        if (max <= 0) return
        val fraction = (left.toFloat() / max).coerceIn(0f, 1f)
        val slot = HudLayout.hotbarSlot(inventory.selected, width, height)
        val y = slot.y + slot.height - 3f * s
        val color = when {
            fraction > 0.5f -> 0x35C035
            fraction > 0.25f -> 0xD0C020
            else -> 0xD03020
        }
        renderer.begin()
        renderer.rect(slot.x + 1f * s, y, (slot.width - 2f * s), 2f * s, 0x101010, 0.85f)
        renderer.rect(slot.x + 1f * s, y, (slot.width - 2f * s) * fraction, 2f * s, color, 0.95f)
        renderer.draw()
    }

    private fun drawBossBars(bars: List<BossBar>) {
        for ((index, bar) in bars.withIndex()) {
            val rect = HudLayout.bossBar(index, width, height)
            if (!renderer.sprite(BossBarStyle.background(bar.color), rect)) {
                renderer.rect(rect, 0x200000, 0.75f)
            }
            BossBarStyle.overlayBackground(bar.overlay)?.let { renderer.sprite(it, rect) }

            val pixels = floor(bar.progress * HudLayout.BOSS_BAR_WIDTH) / HudLayout.BOSS_BAR_WIDTH
            if (pixels <= 0f) continue
            val filled = HudRect(rect.x, rect.y, rect.width * pixels, rect.height)
            if (!renderer.sprite(BossBarStyle.progress(bar.color), filled, uTo = pixels)) {
                renderer.rect(filled, BossBarStyle.fallbackColor(bar.color), 0.95f)
            }
            BossBarStyle.overlayProgress(bar.overlay)?.let {
                renderer.sprite(it, filled, uTo = pixels)
            }
        }
    }

    /**
     * Иконки эффектов справа сверху: фон, картинка эффекта по центру.
     *
     * Порядок внутри группы — по id эффекта, чтобы иконки не перескакивали при обновлении
     * длительности. Эффекты без флага «показывать иконку» (например, от маяка) пропускаются:
     * так делает и ванильный клиент.
     */
    private fun drawEffects(effects: List<ActiveEffect>, s: Float) {
        var beneficial = 0
        var other = 0
        for (effect in effects.sortedBy { it.id }) {
            if (!effect.showIcon) continue
            val index = if (effect.beneficial) beneficial++ else other++
            val rect = HudLayout.effectIcon(effect.beneficial, index, width, height)
            if (!renderer.sprite(EffectHud.background(effect.ambient), rect)) {
                renderer.rect(rect, 0x101010, 0.5f)
            }
            val inset = (HudLayout.EFFECT_SIZE - HudLayout.EFFECT_ICON_SIZE) / 2f * s
            val icon = HudRect(
                rect.x + inset,
                rect.y + inset,
                HudLayout.EFFECT_ICON_SIZE * s,
                HudLayout.EFFECT_ICON_SIZE * s,
            )
            if (!renderer.sprite(EffectHud.spriteKey(effect.name), icon)) {
                renderer.rect(icon, 0x808080, 0.5f)
            }
        }
    }

    private fun appendBossBarNames(        labels: MutableList<TextRenderer.ScreenLabel>,
        bars: List<BossBar>,
        s: Float,
    ) {
        val text = this.text ?: return
        for ((index, bar) in bars.withIndex()) {
            if (bar.name.isEmpty()) continue
            val (centreX, top) = HudLayout.bossBarNameAnchor(index, width, height)
            labels += TextRenderer.ScreenLabel(
                x = centreX - text.textWidth(bar.name, s) / 2f,
                y = top,
                text = bar.name,
                scale = s,
            )
        }
    }

    /**
     * Остаток времени эффектов: мелкие цифры в правом нижнем углу иконки.
     *
     * Раньше иконка показывала только сам эффект, и было не понять, сколько ему ещё жить.
     * Бесконечные эффекты (маяк, кондуит) времени не получают.
     */
    private fun appendEffectTimes(
        labels: MutableList<TextRenderer.ScreenLabel>,
        effects: List<ActiveEffect>,
        s: Float,
    ) {
        val text = this.text ?: return
        var beneficial = 0
        var other = 0
        for (effect in effects.sortedBy { it.id }) {
            if (!effect.showIcon) continue
            val index = if (effect.beneficial) beneficial++ else other++
            val time = EffectHud.effectTime(effect.durationTicks) ?: continue
            val rect = HudLayout.effectIcon(effect.beneficial, index, width, height)
            val scale = s * 0.55f
            val scaleWidth = text.textWidth(time, scale)
            labels += TextRenderer.ScreenLabel(
                x = rect.x + rect.width - scaleWidth - s,
                y = rect.y + rect.height - 6f * s,
                text = time,
                scale = scale,
            )
        }
    }

    private fun appendCounts(labels: MutableList<TextRenderer.ScreenLabel>, inventory: Inventory, s: Float) {        val text = this.text ?: return
        for (slot in 0 until 9) {
            val stack = inventory.menuSlot(inventory.hotbarMenuSlot(slot)) ?: continue
            if (stack.count <= 1) continue
            val cell = HudLayout.hotbarSlot(slot, width, height)
            val value = stack.count.toString()
            labels += TextRenderer.ScreenLabel(
                x = cell.right - 2f * s - text.textWidth(value, s),
                y = cell.bottom - s - 8f * s,
                text = value,
                scale = s,
            )
        }
    }

    private fun appendLevel(labels: MutableList<TextRenderer.ScreenLabel>, vitals: Vitals, s: Float) {
        val text = this.text ?: return
        val bar = HudLayout.xpBar(width, height)
        val value = vitals.level.toString()
        labels += TextRenderer.ScreenLabel(
            x = bar.centreX - text.textWidth(value, s) / 2f,
            y = bar.centreY - 4f * s,
            text = value,
            scale = s,
        )
    }

    private fun itemNameLabel(itemName: String, s: Float, hasArmour: Boolean): TextRenderer.ScreenLabel {
        val text = this.text ?: return TextRenderer.ScreenLabel(0f, 0f, "", s)
        val (centreX, top) = HudLayout.itemNameAnchor(width, height, hasArmour)
        return TextRenderer.ScreenLabel(
            x = centreX - text.textWidth(itemName, s) / 2f,
            y = top,
            text = itemName,
            scale = s,
        )
    }

    private companion object {
        /** Сколько строк чата видно одновременно. */
        const val CHAT_LINES = 10
        const val CHAT_VISIBLE_SECONDS = 8.0
        const val CHAT_FADE_SECONDS = 2.0
        /** Сделок жителя видно в списке сразу; остальные — прокруткой. */
        const val TRADE_ROWS = 7
    }

    override fun close() {
        renderer.close()
    }
}

/**
 * Прозрачность строки над хотбаром: две секунды полностью, третья — плавно в ноль.
 * Ноль в [atNanos] означает «время неизвестно» — такие строки не гасим.
 */
internal fun actionBarAlpha(atNanos: Long, nowNanos: Long): Float {
    if (atNanos <= 0L) return 1f
    val age = (nowNanos - atNanos) / 1_000_000_000.0
    return when {
        age < 2.0 -> 1f
        age < 3.0 -> (3.0 - age).toFloat()
        else -> 0f
    }
}



/** Цвет задержки в списке игроков: зелёный, жёлтый, оранжевый, красный. */
fun pingColor(ping: Int): Int = when {
    ping < 0 -> 0xAAAAAA
    ping < 150 -> 0x55FF55
    ping < 300 -> 0xFFFF55
    ping < 600 -> 0xFFAA00
    else -> 0xFF5555
}
/** Готовность удара по времени с последнего удара: 0.5 с на полный замах. */
fun attackCooldown(elapsedNanos: Long): Float {
    if (elapsedNanos < 0L) return 1f
    return (elapsedNanos / 500_000_000.0).coerceIn(0.0, 1.0).toFloat()
}





