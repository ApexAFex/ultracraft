package mcplus.app

import mcplus.app.gl.GlView
import mcplus.app.gl.TextureAtlas
import mcplus.auth.Account
import mcplus.auth.AccountStore
import mcplus.auth.AuthConfig
import mcplus.auth.AuthException
import mcplus.auth.AuthManager
import mcplus.auth.MinecraftSession
import mcplus.net.BlockInteraction
import mcplus.net.BlockTable
import mcplus.net.EncryptionRequiredException
import mcplus.net.JoinResult
import mcplus.net.MinecraftClient
import mcplus.net.ServerAuthenticator
import mcplus.net.ServerDisconnectException
import mcplus.net.ServerStatus
import mcplus.net.Session
import mcplus.net.StatusClient
import mcplus.net.World
import mcplus.net.WorldCollector
import kotlin.math.floor
import kotlin.system.exitProcess

private const val DEFAULT_TARGET = "127.0.0.1:25565"

fun main(args: Array<String>) {
    CrashReport.install()
    try {
        dispatch(args.toList())
    } catch (e: ServerDisconnectException) {
        // Kicked while waiting for chunks, or anywhere outside the game loop.
        CrashReport.report("Сервер закрыл соединение", e.message ?: "без причины")
    }
}

private fun dispatch(args: List<String>) {
    // Dialogs are for the window only. A console command that dies must not pop a modal
    // window on the desktop — nobody asked for one, nothing can close it from the terminal,
    // and it hides the real message behind a click. Console runs get stderr and the log file.
    // Self-tests never stop on a dialog nobody will click either.
    val opensWindow = args.isEmpty() || args[0] == "window"
    CrashReport.showDialogs = opensWindow && "--demo" !in args
    when {
        args.isEmpty() -> windowCommand(emptyList())
        args[0] == "join" -> joinCommand(args.drop(1))
        args[0] == "world" -> worldCommand(args.drop(1))
        args[0] == "view" -> viewCommand(args.drop(1))
        args[0] == "window" -> windowCommand(args.drop(1))
        args[0] == "watch" -> watchCommand(args.drop(1))
        args[0] == "mine" -> mineCommand(args.drop(1))
        args[0] == "place" -> placeCommand(args.drop(1))
        args[0] == "use" -> useItemCommand(args.drop(1))
        args[0] == "hotbar" -> hotbarCommand(args.drop(1))
        args[0] == "hud" -> hudCommand(args.drop(1))
        args[0] == "textures" -> texturesCommand(args.drop(1))
        args[0] == "container" -> containerCommand(args.drop(1))
        args[0] == "click" -> clickCommand(args.drop(1))
        args[0] == "chunkdump" -> chunkDumpCommand(args.drop(1))
        args[0] == "login" -> loginCommand(args.drop(1))
        args[0] == "logout" -> logoutCommand(args.drop(1))
        args[0] == "ping" -> pingCommand(args.drop(1))
        args[0] == "--help" || args[0] == "-h" || args[0] == "help" -> printUsage()
        // `--version` раньше попадал в ping и клиент пытался подключиться к «--version:25565».
        args[0] == "--version" || args[0] == "-v" || args[0] == "version" -> printVersion()
        else -> pingCommand(args.toList())
    }
}

// ---------------------------------------------------------------- ping

private fun pingCommand(args: List<String>) {
    var target: String? = null
    var protocol = StatusClient.PROTOCOL_VERSION
    var dumpJson = false

    var index = 0
    while (index < args.size) {
        when (val arg = args[index]) {
            "--protocol" -> protocol = args.getOrNull(++index)?.toIntOrNull()
                ?: fail("--protocol требует число, например --protocol 777")
            "--json" -> dumpJson = true
            "--help", "-h" -> { printUsage(); return }
            else -> if (target == null) target = arg else fail("Лишний аргумент: $arg")
        }
        index++
    }

    val (host, port) = parseAddress(target ?: DEFAULT_TARGET)

    val status = try {
        StatusClient.ping(host, port, protocol)
    } catch (e: Exception) {
        fail("Не удалось подключиться к $host:$port — ${e.message ?: e::class.simpleName}")
    }

    if (dumpJson) {
        println(status.rawJson)
    } else {
        printStatus(host, port, protocol, status)
    }
}

private fun printStatus(host: String, port: Int, protocol: Int, status: ServerStatus) {
    val version = buildString {
        append(status.versionName ?: "неизвестно")
        status.protocolVersion?.let { append(" — протокол $it") }
    }
    val players = if (status.online != null || status.max != null) {
        "${status.online ?: "?"} / ${status.max ?: "?"}"
    } else {
        "скрыто"
    }

    printRows(
        listOf(
            "Сервер" to "$host:$port",
            "Версия" to version,
            "Игроки" to players,
            "MOTD" to status.motd.stripLegacyFormatting().ifBlank { "—" },
            "Пинг" to (status.roundTripMs?.let { "$it мс" } ?: "—"),
            "Наш протокол" to protocol.toString(),
        ),
    )
}

// ---------------------------------------------------------------- join

private fun joinCommand(args: List<String>) {
    val options = parseLoginArgs(args) ?: return
    val (host, port) = parseAddress(options.target ?: DEFAULT_TARGET)

    val session = connect(host, port, options)

    session.use { printJoin(host, port, it.joinResult) }
}

private fun printJoin(host: String, port: Int, result: JoinResult) {
    val game = result.joinGame
    val registryNames = result.registries.registryIds.map { it.removePrefix("minecraft:") }
    val registries = when {
        registryNames.isEmpty() -> "не пришли"
        registryNames.size <= 8 -> "${registryNames.size}: ${registryNames.joinToString(", ")}"
        else -> "${registryNames.size}: ${registryNames.take(8).joinToString(", ")}, …"
    }

    printRows(
        listOf(
            "Сервер" to "$host:$port",
            "Профиль" to "${result.profile.name} (${result.profile.uuid})",
            "Протокол" to result.protocolVersion.toString(),
            "Мир" to game.dimensionName,
            "Измерения" to game.dimensionNames.joinToString(", "),
            "Тип мира" to "id ${game.dimensionTypeId}",
            "Режим" to game.gameModeName,
            "Сущность" to game.entityId.toString(),
            "Дальность" to "обзор ${game.viewDistance}, симуляция ${game.simulationDistance}",
            "Игроков" to "до ${game.maxPlayers}",
            "Online-mode" to if (game.onlineMode) "да" else "нет",
            "Плоский мир" to if (game.flatWorld) "да" else "нет",
            "Реестры" to registries,
            "Измерений" to result.registries.dimensionTypeCount.toString(),
            "Флаги" to result.featureFlags.joinToString(", ").ifBlank { "—" },
        ),
    )
}

// ---------------------------------------------------------------- world

private fun worldCommand(args: List<String>) {
    val options = parseLoginArgs(args) ?: return
    val size = options.chunks.coerceIn(1, 9)
    val (host, port) = parseAddress(options.target ?: DEFAULT_TARGET)
    val blocks = findBlockTable(options.blocks)

    val session = connect(host, port, options)

    session.use {
        val world = WorldCollector(it).collect(maxChunks = maxOf(81, size * size * 4))
        if (world.chunkCount == 0) fail("Сервер не прислал ни одного чанка за отведённое время")

        val position = it.playerPosition
        val centerChunkX = if (position != null) floor(position.x / 16.0).toInt() else 0
        val centerChunkZ = if (position != null) floor(position.z / 16.0).toInt() else 0

        printRows(
            listOf(
                "Сервер" to "$host:$port",
                "Профиль" to it.joinResult.profile.name,
                "Мир" to it.joinResult.joinGame.dimensionName,
                "Точка" to (position?.let { p -> "%.1f, %.1f, %.1f".format(p.x, p.y, p.z) } ?: "неизвестна"),
                "Центр" to "чанк ($centerChunkX, $centerChunkZ)",
                "Чанков" to "${world.chunkCount} (рисуем ${size}x$size)",
                "Состояний" to blocks.stateCount.toString(),
            ),
        )
        println()
        println(AsciiMap.render(world, blocks, centerChunkX, centerChunkZ, size))
        println(AsciiMap.legend())

        options.at?.let { (x, y, z) ->
            val state = world.blockAt(x, y, z)
            val name = if (state == World.UNKNOWN) "чанк не загружен" else "${blocks.nameOf(state)} ($state)"
            println("Блок $x, $y, $z по данным сервера: $name")
        }
    }
}

// ---------------------------------------------------------------- view

private fun viewCommand(args: List<String>) {
    val options = parseLoginArgs(args) ?: return
    val size = options.chunks.coerceIn(3, 15)
    val radius = (size - 1) / 2
    val (host, port) = parseAddress(options.target ?: DEFAULT_TARGET)
    val blocks = findBlockTable(options.blocks)

    val session = connect(host, port, options)

    session.use {
        // Only a small area is awaited; the rest streams in while the window is open.
        val world = WorldCollector(it).collect(maxChunks = 25, durationMs = 1_500)
        if (world.chunkCount == 0) fail("Сервер не прислал ни одного чанка за отведённое время")

        val position = it.playerPosition
        val centerChunkX = if (position != null) floor(position.x / 16.0).toInt() else 0
        val centerChunkZ = if (position != null) floor(position.z / 16.0).toInt() else 0

        val output = java.io.File(options.output ?: "screenshots/world.png")
        val started = System.currentTimeMillis()
        WorldRenderer.render(world, blocks, centerChunkX, centerChunkZ, radius, output)
        val elapsed = System.currentTimeMillis() - started

        printRows(
            listOf(
                "Сервер" to "$host:$port",
                "Мир" to it.joinResult.joinGame.dimensionName,
                "Центр" to "чанк ($centerChunkX, $centerChunkZ)",
                "Чанков" to world.chunkCount.toString(),
                "Область" to "${size}x$size чанков (${size * 16} блоков)",
                "Рендер" to "$elapsed мс",
                "Файл" to output.absolutePath,
            ),
        )
    }
}

// ---------------------------------------------------------------- chunkdump

/**
 * Debug tool: stores raw `Chunk Data` packet bodies, so protocol work can be done against
 * real bytes instead of guesses. Bodies are named by chunk coordinates.
 */
private fun chunkDumpCommand(args: List<String>) {
    val options = parseLoginArgs(args) ?: return
    val (host, port) = parseAddress(options.target ?: DEFAULT_TARGET)
    val directory = java.io.File("tools/chunks").apply { mkdirs() }

    val session = connect(host, port, options)

    session.use {
        val deadline = System.currentTimeMillis() + 4_000
        var written = 0
        while (System.currentTimeMillis() < deadline && written < 9) {
            val packet = it.receive()
            if (packet.id != mcplus.net.proto.Protocol777.Play.CHUNK_DATA) continue

            val reader = mcplus.protocol.ByteReader(packet.body)
            val chunkX = reader.readInt()
            val chunkZ = reader.readInt()
            java.io.File(directory, "chunk_${chunkX}_${chunkZ}.bin").writeBytes(packet.body)
            written++
        }
        println("сохранено чанков: $written в ${directory.absolutePath}")
    }
}

// ---------------------------------------------------------------- watch

/**
 * Debug tool: watches the world for a few seconds and reports which entities moved.
 *
 * This is how "others see us walk" gets verified without a second human: run it next to a
 * moving client and look for a player entity carrying that client's UUID whose travelled
 * distance is not zero.
 */
private fun watchCommand(args: List<String>) {
    val options = parseLoginArgs(args) ?: return
    val (host, port) = parseAddress(options.target ?: DEFAULT_TARGET)

    val session = connect(host, port, options)

    session.use {
        val tracker = mcplus.net.EntityTracker()
        it.startReading { packet -> tracker.onPacket(packet) }

        printRows(
            listOf(
                "Сервер" to "$host:$port",
                "Наблюдаю" to "${options.seconds} с",
                "Профиль" to it.joinResult.profile.name,
            ),
        )

        // Entities are remembered after they leave: a short visit (someone joins, walks past,
        // logs out) would otherwise vanish from the report.
        val seen = LinkedHashMap<Int, mcplus.net.TrackedEntity>()
        val deadline = System.currentTimeMillis() + options.seconds * 1000L
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(250)
            tracker.tick(1.0) // snap every position instead of easing towards it
            for (entity in tracker.snapshot()) seen[entity.id] = entity
        }

        val entities = seen.values.sortedByDescending { entity -> entity.movedDistance }
        println("Сущностей сейчас: ${tracker.count}, за сеанс видно: ${entities.size}, пакетов движения: ${tracker.movementPackets}")
        for (entity in entities.take(200)) {
            println(
                "  id=${entity.id} type=${entity.type} ${entity.uuid} (%.1f, %.1f, %.1f) прошло %.1f блоков"
                    .format(entity.x, entity.y, entity.z, entity.movedDistance),
            )
        }
    }
}

// ---------------------------------------------------------------- mine

/**
 * Protocol experiment: dig one block and report what the server did about it.
 *
 * Breaking is a conversation the server never explains, so this command holds the block for a
 * given number of ticks, releases, and prints whether a block update came back and what the
 * server thinks is there now.
 */
private fun mineCommand(args: List<String>) {
    val options = parseLoginArgs(args) ?: return
    val hold = options.seconds.coerceAtLeast(1) * 20
    val (host, port) = parseAddress(options.target ?: DEFAULT_TARGET)
    val blocks = findBlockTable(options.blocks)

    val session = connect(host, port, options)

    session.use { open ->
        val world = WorldCollector(open).collect(maxChunks = 25, durationMs = 2_000)
        val standing = open.playerPosition
        val (x, y, z) = options.at ?: run {
            // By default dig a block beside the feet, not the one under them: this command
            // has no physics, so digging the block underfoot leaves the player standing in
            // the air, and the server kicks for "floating too long" after a few seconds.
            val px = kotlin.math.floor(standing?.x ?: 0.0).toInt()
            val py = kotlin.math.floor(standing?.y ?: 0.0).toInt() - 1
            val pz = kotlin.math.floor(standing?.z ?: 0.0).toInt()
            val beside = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
                .map { (dx, dz) -> Triple(px + dx, py, pz + dz) }
                .firstOrNull { world.blockAt(it.first, it.second, it.third) != 0 }
            beside ?: Triple(px, py, pz)
        }
        val start = world.blockAt(x, y, z)
        println("Игрок в ${standing?.let { "%.1f, %.1f, %.1f".format(it.x, it.y, it.z) }}")
        println("Блок $x, $y, $z до копания: ${blocks.nameOf(start)}")

        // The server only starts ticking a joining player after it has seen enough client ticks
        // (its own fallback is 60), and actions sent before that are ignored.
        println("Жду загрузки игрока на сервере: 70 тиков…")
        repeat(70) {
            Thread.sleep(50)
            open.send(mcplus.net.PlayerMovement.tickEnd())
        }

        var sequence = 0
        open.send(BlockInteraction.playerAction(BlockInteraction.START_DESTROY_BLOCK, x, y, z, 1, sequence++))
        println("Держу $hold тиков (${hold * 50} мс)…")
        // The server applies actions per client tick, so the tick delimiter has to run while
        // the button is held. The rotation goes along too: the server looks at the block with
        // its own copy of our head direction.
        val lookDown = mcplus.net.PlayerMovement.positionRotation(
            standing?.x ?: 0.0, standing?.y ?: 0.0, standing?.z ?: 0.0,
            0f, 1.5f, mcplus.net.PlayerMovement.ON_GROUND,
        )
        var held = 0
        // A dropped connection ends the hold early: waiting out the rest of the time would
        // only make the command look frozen.
        while (held < hold && !open.isClosed) {
            Thread.sleep(50)
            open.send(lookDown)
            open.send(mcplus.net.PlayerMovement.tickEnd())
            held++
        }
        if (open.isClosed) {
            println("Сервер закрыл соединение на ${held}-м тике: ${open.closeReason ?: "без причины"}")
            return
        }
        open.send(BlockInteraction.playerAction(BlockInteraction.STOP_DESTROY_BLOCK, x, y, z, 1, sequence++))
        open.send(mcplus.net.PlayerMovement.tickEnd())

        val deadline = System.currentTimeMillis() + 2_000
        var answer: Int? = null
        var lost: String? = null
        try {
            while (System.currentTimeMillis() < deadline) {
                val packet = open.receive()
                if (packet.id != mcplus.net.proto.Protocol777.Play.BLOCK_UPDATE) continue
                val reader = mcplus.protocol.ByteReader(packet.body)
                val changed = reader.readPosition()
                val state = reader.readVarInt()
                if (changed.x != x || changed.y != y || changed.z != z) continue
                answer = state
                // Updates about this position can also correct our stale copy of the world,
                // so only "air" is the final answer; anything else is remembered and waited out.
                if (state == 0) break
            }
        } catch (e: java.net.SocketTimeoutException) {
            // Silence is a valid answer here, so it must not end the command as a crash.
        } catch (e: java.io.IOException) {
            // A dropped connection (the server kicked us, or it stopped) is an answer too:
            // say it and stay a diagnostic command, not a crash with a stack trace.
            lost = e.message ?: e.javaClass.simpleName
        }
        val kickReason = open.closeReason
        when {
            lost != null -> println("Соединение закрыто: $lost")
            kickReason != null -> println("Сервер закрыл соединение: $kickReason")
            else -> when (val state = answer) {
                null -> println("Сервер ничего не прислал за 2 секунды: блок не изменился")
                0 -> println("Сервер сломал блок: air")
                else -> println("Сервер вернул блок: ${blocks.nameOf(state)} ($state)")
            }
        }
    }
}

// ---------------------------------------------------------------- inventory

/**
 * Shows what the player carries and which hotbar slot is held.
 *
 * Without `--slot` it only reports. The inventory arrives right after the join, so the command
 * waits for a few chunks first: a player who is not in the world yet has no inventory either.
 */
private fun hotbarCommand(args: List<String>) {
    var slot: Int? = null
    val rest = ArrayList<String>()
    var index = 0
    while (index < args.size) {
        if (args[index] == "--slot") {
            slot = args.getOrNull(++index)?.toIntOrNull() ?: fail("--slot требует число от 1 до 9")
        } else {
            rest += args[index]
        }
        index++
    }
    val options = parseLoginArgs(rest) ?: return
    val (host, port) = parseAddress(options.target ?: DEFAULT_TARGET)

    val session = connect(host, port, options)
    session.use { open ->
        WorldCollector(open).collect(maxChunks = 25, durationMs = 1_500)
        // The slot switch is answered by the server; give the answer time to arrive.
        slot?.let {
            open.selectSlot(it - 1)
            open.drain(300)
        }
        printInventory(open.inventory)
    }
}

/**
 * Prints the menu the way the server numbered it: crafting result and grid, the cursor, then the
 * player's slots. Everything here is the server's answer, not a prediction.
 */
private fun printInventory(inventory: mcplus.net.Inventory) {
    fun nameOf(stack: mcplus.net.Inventory.Stack?): String =
        when {
            stack == null -> "—"
            !stack.isKnown -> "? × ${stack.count}"
            else -> "${inventory.displayNameOf(stack)} × ${stack.count}" +
                if (stack.enchantments.isEmpty()) "" else " +${stack.enchantments.size} зач."
        }

    println("Выбран слот ${inventory.selected + 1}: ${inventory.heldName() ?: "пусто"}")
    println("  курсор: ${nameOf(inventory.carriedOrNull())}")
    println("  результат крафта (0): ${nameOf(inventory.menuSlot(0))}")
    for (slot in 1..4) println("  сетка крафта ($slot): ${nameOf(inventory.menuSlot(slot))}")

    val contents = inventory.contents()
    if (contents.isEmpty()) {
        println("  (инвентарь пуст)")
    } else {
        for ((slot, stack) in contents) {
            val where = if (slot in 0..8) "хотбар ${slot + 1}" else "слот $slot"
            println("  $where: ${nameOf(stack)}")
        }
    }
}

/**
 * Печатает здоровье, голод и опыт — ровно те числа, по которым рисуется HUD.
 *
 * Нужна для проверки без окна и без глаз: `Set Health` и `Set Experience` приходят сразу
 * после входа, а урон можно нанести снаружи через RCON (`damage <ник> 5`).
 */
private fun hudCommand(args: List<String>) {
    var seconds = 3
    val rest = ArrayList<String>()
    var index = 0
    while (index < args.size) {
        if (args[index] == "--seconds") {
            seconds = args.getOrNull(++index)?.toIntOrNull() ?: fail("--seconds требует число секунд")
        } else {
            rest += args[index]
        }
        index++
    }
    val options = parseLoginArgs(rest) ?: return
    val (host, port) = parseAddress(options.target ?: DEFAULT_TARGET)

    val session = connect(host, port, options)
    session.use { open ->
        // Мир не нужен: сервер присылает здоровье сразу после входа, а чужие пакеты
        // разбирает сам Session. Ждём, пока придут обновления.
        open.drain(seconds * 1_000L)
        printVitals(open.vitals)
        printArmour(open.inventory)
        printBossBars(open)
        printEffects(open)
    }
}

/**
 * Надетая броня: очки (по ним HUD рисует ряд значков) и что именно надето.
 *
 * Очки берутся из таблицы предметов, потому что на проводе у стека только id.
 */
private fun printArmour(inventory: mcplus.net.Inventory) {
    val names = listOf("шлем", "нагрудник", "штаны", "ботинки")
    val worn = (0..3).mapNotNull { index ->
        val stack = inventory.armourStack(index) ?: return@mapNotNull null
        "%s %s (%d)".format(names[index], inventory.nameOf(stack) ?: "?", inventory.armourOf(stack))
    }
    if (worn.isEmpty()) {
        println("Броня     нет")
        return
    }
    println("Броня     ${inventory.armourPoints()} очков")
    for (line in worn) println("  $line")
}

/**
 * Эффекты на игроке — то, что HUD рисует иконками справа сверху.
 *
 * Длительность переводится в секунды условно (20 тиков = секунда): она уменьшается на сервере,
 * и клиент только показывает присланное число.
 */
private fun printEffects(session: Session) {
    val effects = session.effects.snapshot()
    if (effects.isEmpty()) {
        println("Эффекты: нет")
        return
    }
    println("Эффекты: ${effects.size}")
    for (effect in effects) {
        val kind = when (effect.category) {
            mcplus.net.EffectCategory.BENEFICIAL -> "полезный"
            mcplus.net.EffectCategory.HARMFUL -> "вредный"
            mcplus.net.EffectCategory.NEUTRAL -> "нейтральный"
        }
        println(
            "  %s %d — %.1f с, %s%s%s".format(
                effect.name, effect.amplifier + 1, effect.durationTicks / 20.0,
                kind, if (effect.ambient) ", фоновый" else "",
                if (effect.showIcon) "" else ", без иконки",
            ),
        )
    }
}

/**
 * Полосы босса — то, что HUD рисует сверху. Имена, доли и оформление приходят от сервера:
 * дракон и wither заводят полосу сами, `/bossbar` — вручную (её и используют в проверке).
 */
private fun printBossBars(session: Session) {
    val bars = session.bossBars.snapshot()
    if (bars.isEmpty()) {
        println("Полосы босса: нет")
        return
    }
    println("Полосы босса: ${bars.size}")
    for (bar in bars) {
        val color = when (bar.color.name) {
            "PINK" -> "розовая"
            "BLUE" -> "синяя"
            "RED" -> "красная"
            "GREEN" -> "зелёная"
            "YELLOW" -> "жёлтая"
            "PURPLE" -> "фиолетовая"
            else -> "белая"
        }
        val overlay = when (bar.overlay.name) {
            "PROGRESS" -> "сплошная"
            "NOTCHED_6" -> "насечки 6"
            "NOTCHED_10" -> "насечки 10"
            "NOTCHED_12" -> "насечки 12"
            else -> "насечки 20"
        }
        println(
            "  «${bar.name.ifEmpty { "без имени" }}» — %.0f%%, %s, %s, затемнение %s, музыка %s, туман %s"
                .format(
                    bar.progress * 100f, color, overlay,
                    if (bar.darkenScreen) "да" else "нет",
                    if (bar.playMusic) "да" else "нет",
                    if (bar.createWorldFog) "да" else "нет",
                ),
        )
    }
}

private fun printVitals(vitals: mcplus.net.Vitals) {
    printRows(
        listOf(
            "Здоровье" to "%.1f из %.0f".format(vitals.health, mcplus.net.Vitals.MAX_HEALTH),
            "Голод" to "${vitals.food} из ${mcplus.net.Vitals.MAX_FOOD}",
            "Насыщение" to "%.1f".format(vitals.saturation),
            "Опыт" to "уровень ${vitals.level}, полоса %.2f, всего ${vitals.xpTotal}".format(vitals.xpProgress),
            "Состояние" to if (vitals.dead) "мёртв" else "жив",
        ),
    )
}

/**
 * Clicks menu slots in order — the only way to move items or craft.
 *
 * `--slots 36,1,0,37` takes the stack from the first hotbar slot, puts it into the crafting grid,
 * takes the result and puts it into the second hotbar slot. Menu numbering: 0 result, 1..4 grid,
 * 9..35 inventory, 36..44 hotbar, 45 offhand.
 *
 * The whole sequence must be one connection: the cursor stack lives in the session, not on disk.
 */
private fun clickCommand(args: List<String>) {
    var slotsArg: String? = null
    var button = 0
    var quick = false
    val rest = ArrayList<String>()
    var index = 0
    while (index < args.size) {
        when (args[index]) {
            "--slots" -> slotsArg = args.getOrNull(++index) ?: fail("--slots требует список слотов")
            "--button" -> button = args.getOrNull(++index)?.toIntOrNull() ?: fail("--button требует число")
            "--quick" -> quick = true
            else -> rest += args[index]
        }
        index++
    }
    val slots = (slotsArg ?: fail("--slots обязателен: номера слотов меню через запятую"))
        .split(',')
        .map { it.trim().toIntOrNull() ?: fail("В --slots не число: $it") }

    val options = parseLoginArgs(rest) ?: return
    val (host, port) = parseAddress(options.target ?: DEFAULT_TARGET)

    val session = connect(host, port, options)
    session.use { open ->
        WorldCollector(open).collect(maxChunks = 25, durationMs = 1_500)
        println("Жду загрузки игрока на сервере: 70 тиков…")
        repeat(70) {
            Thread.sleep(50)
            open.send(mcplus.net.PlayerMovement.tickEnd())
        }

        println("До кликов:")
        printInventory(open.inventory)

        for (slot in slots) {
            open.clickSlot(
                slot,
                button,
                if (quick) mcplus.net.ContainerInput.QUICK_MOVE else mcplus.net.ContainerInput.PICKUP,
            )
            // The server answers with the slots it changed; drain() lets those answers in.
            open.drain(400)
            println("После клика в слот $slot:")
            printInventory(open.inventory)
        }
    }
}

/**
 * Places one block from the held item and reports what the server did with it.
 *
 * `--at x,y,z` is the block that is *clicked*, `--face` is which side of it (0 = -Y, 1 = +Y,
 * 2 = -Z, 3 = +Z, 4 = -X, 5 = +X). The new block appears in the neighbour on that side, which is
 * what the command watches for in `Block Update`.
 */
private fun placeCommand(args: List<String>) {
    var face = 1
    var slot: Int? = null
    val rest = ArrayList<String>()
    var index = 0
    while (index < args.size) {
        when (args[index]) {
            "--face" -> face = args.getOrNull(++index)?.toIntOrNull() ?: fail("--face требует число 0..5")
            "--slot" -> slot = args.getOrNull(++index)?.toIntOrNull() ?: fail("--slot требует число от 1 до 9")
            else -> rest += args[index]
        }
        index++
    }
    if (face !in 0..5) fail("--face ждёт число 0..5")
    val options = parseLoginArgs(rest) ?: return
    val (host, port) = parseAddress(options.target ?: DEFAULT_TARGET)
    val blocks = findBlockTable(options.blocks)

    val session = connect(host, port, options)
    session.use { open ->
        val world = WorldCollector(open).collect(maxChunks = 25, durationMs = 2_000)
        val standing = open.playerPosition
        val (x, y, z) = options.at ?: run {
            val px = kotlin.math.floor(standing?.x ?: 0.0).toInt()
            val py = kotlin.math.floor(standing?.y ?: 0.0).toInt() - 1
            val pz = kotlin.math.floor(standing?.z ?: 0.0).toInt()
            // Two blocks away, not one: the player's body overlaps the neighbouring cell, and the
            // server refuses to place a block into a space a player stands in.
            val beside = listOf(2 to 0, -2 to 0, 0 to 2, 0 to -2, 1 to 1, -1 to 1, 1 to -1, -1 to -1)
                .map { (dx, dz) -> Triple(px + dx, py, pz + dz) }
                // Prefer a block with room above it: otherwise the spot to place into is already
                // occupied, and the command only sees the server correcting our copy of the world.
                .sortedByDescending { (bx, by, bz) -> if (world.blockAt(bx, by + 1, bz) == 0) 1 else 0 }
                .firstOrNull { world.blockAt(it.first, it.second, it.third) != 0 }
            beside ?: Triple(px, py, pz)
        }
        val target = world.blockAt(x, y, z)
        println("Игрок в ${standing?.let { "%.1f, %.1f, %.1f".format(it.x, it.y, it.z) }}")
        println("Целевой блок $x, $y, $z: ${blocks.nameOf(target)}")

        println("Жду загрузки игрока на сервере: 70 тиков…")
        repeat(70) {
            Thread.sleep(50)
            open.send(mcplus.net.PlayerMovement.tickEnd())
        }

        slot?.let { open.selectSlot(it - 1) }
        val held = open.inventory.heldName()
        println("В руке: ${held ?: "пусто"}")

        val (dx, dy, dz) = when (face) {
            0 -> Triple(0, -1, 0)
            1 -> Triple(0, 1, 0)
            2 -> Triple(0, 0, -1)
            3 -> Triple(0, 0, 1)
            4 -> Triple(-1, 0, 0)
            else -> Triple(1, 0, 0)
        }
        val nx = x + dx
        val ny = y + dy
        val nz = z + dz

        var sequence = 0
        open.send(
            mcplus.net.BlockInteraction.useItemOn(x, y, z, face, 0.5f, 0.5f, 0.5f, sequence++),
        )
        open.send(mcplus.net.PlayerMovement.tickEnd())

        val deadline = System.currentTimeMillis() + 2_000
        var answer: Int? = null
        var lost: String? = null
        try {
            while (System.currentTimeMillis() < deadline) {
                val packet = open.receive()
                if (packet.id != mcplus.net.proto.Protocol777.Play.BLOCK_UPDATE) continue
                val reader = mcplus.protocol.ByteReader(packet.body)
                val changed = reader.readPosition()
                if (changed.x != nx || changed.y != ny || changed.z != nz) continue
                answer = reader.readVarInt()
                if (answer != 0) break
            }
        } catch (e: java.net.SocketTimeoutException) {
            // Silence is an answer: nothing was placed.
        } catch (e: java.io.IOException) {
            lost = e.message ?: e.javaClass.simpleName
        }

        val kickReason = open.closeReason
        when {
            lost != null -> println("Соединение закрыто: $lost")
            kickReason != null -> println("Сервер закрыл соединение: $kickReason")
            answer == null -> println("Блок $nx, $ny, $nz не изменился: сервер ничего не поставил")
            answer == 0 -> println("Странно: в $nx, $ny, $nz теперь воздух")
            else -> println("Сервер поставил ${blocks.nameOf(answer!!)} в $nx, $ny, $nz")
        }
    }
}

// ---------------------------------------------------------------- use

/**
 * Проверка `Use Item`: правый клик по воздуху (еда, лук, жемчуг).
 *
 * Клиент шлёт пакет несколько раз за секунду и печатает еду и эффекты: так видно, принял
 * ли сервер действие. В окне тот же пакет уходит по правому клику мимо блока.
 */
private fun useItemCommand(args: List<String>) {
    var seconds = 8
    var slot = 0
    val rest = ArrayList<String>()
    var index = 0
    while (index < args.size) {
        when (args[index]) {
            "--seconds" -> seconds = args.getOrNull(++index)?.toIntOrNull() ?: fail("--seconds требует число")
            "--slot" -> slot = args.getOrNull(++index)?.toIntOrNull()?.minus(1) ?: fail("--slot требует число 1..9")
            else -> rest += args[index]
        }
        index++
    }
    if (slot !in 0..8) fail("--slot ждёт число от 1 до 9")
    val options = parseLoginArgs(rest) ?: return
    val (host, port) = parseAddress(options.target ?: DEFAULT_TARGET)
    val session = connect(host, port, options)

    session.use { open ->
        open.startReading { }
        // В руке должен быть нужный предмет, иначе сервер просто проигнорирует действие.
        open.selectSlot(slot)
        Thread.sleep(600)
        val until = System.currentTimeMillis() + seconds * 1000L
        var sequence = 0
        println("Жму «использовать предмет» $seconds с; в руке: ${open.inventory.heldName() ?: "пусто"}")
        println("Еда: ${open.vitals.food}, эффекты: ${open.effects.snapshot().joinToString { it.name }}")
        while (System.currentTimeMillis() < until) {
            open.send(mcplus.net.BlockInteraction.useItem(sequence++, 0f, 0f))
            Thread.sleep(400)
        }
        println("Еда: ${open.vitals.food}, эффекты: ${open.effects.snapshot().joinToString { it.name }}")
        println("В руке: ${open.inventory.heldName() ?: "пусто"}")
    }
}

// ---------------------------------------------------------------- login

private fun loginCommand(args: List<String>) {
    var clientIdArg: String? = null
    var storePath: String? = null
    var tenantArg: String? = null

    var index = 0
    while (index < args.size) {
        when (val arg = args[index]) {
            "--client-id" -> clientIdArg = args.getOrNull(++index) ?: fail("--client-id требует значение")
            "--tenant" -> tenantArg = args.getOrNull(++index) ?: fail("--tenant требует значение")
            "--store" -> storePath = args.getOrNull(++index) ?: fail("--store требует путь")
            "--help", "-h" -> { printUsage(); return }
            else -> fail("Лишний аргумент: $arg")
        }
        index++
    }

    val storeFile = resolveStoreFile(storePath)
    val store = AccountStore(storeFile)
    val config = AuthConfig(configFileFor(storeFile))

    val clientId = clientIdArg
        ?: System.getenv("MCPLUS_CLIENT_ID")
        ?: config.clientId()
        ?: fail(
            "Нужен client id приложения Azure.\n" +
                "Как получить — docs/auth-setup.md, затем задай MCPLUS_CLIENT_ID или флаг --client-id.",
        )
    val tenant = tenantArg ?: System.getenv("MCPLUS_TENANT") ?: config.tenant()

    // Remember the id so the next runs need no flags and no environment variables.
    if (clientIdArg != null || System.getenv("MCPLUS_CLIENT_ID") != null) {
        config.save(clientId, tenant)
        println("  client id сохранён в ${config.path}")
    }

    val auth = AuthManager(clientId, store, tenant, log = { line -> println("  $line") })

    val account = try {
        auth.silentLogin() ?: auth.loginWithDeviceCode()
    } catch (e: AuthException) {
        fail(e.message ?: "Не удалось войти через Microsoft")
    }

    printAccount(account, store)
}

private fun printAccount(account: Account, store: AccountStore) {
    val expires = java.time.Instant.ofEpochSecond(account.accessTokenExpiresAt)
        .atZone(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
    printRows(
        listOf(
            "Профиль" to "${account.name} (${account.uuid})",
            "Java Edition" to if (account.ownsMinecraft) "есть" else "НЕ найдена",
            "Токен" to "действует до $expires",
            "Файл" to store.path,
        ),
    )
}

private fun logoutCommand(args: List<String>) {
    var storePath: String? = null
    var index = 0
    while (index < args.size) {
        when (val arg = args[index]) {
            "--store" -> storePath = args.getOrNull(++index) ?: fail("--store требует путь")
            "--help", "-h" -> { printUsage(); return }
            else -> fail("Лишний аргумент: $arg")
        }
        index++
    }

    val file = resolveStoreFile(storePath)
    if (file.isFile) {
        file.delete()
        println("Учётная запись удалена: ${file.absolutePath}")
    } else {
        println("Сохранённой учётной записи нет")
    }
}

/** Keeps `.mcplus/account.json` next to `settings.gradle.kts`, wherever the process was started. */
private fun resolveStoreFile(explicit: String?): java.io.File {
    if (explicit != null) return java.io.File(explicit)
    var dir: java.io.File? = java.io.File(".").absoluteFile
    while (dir != null) {
        if (java.io.File(dir, "settings.gradle.kts").isFile) {
            return java.io.File(dir, ".mcplus/account.json")
        }
        dir = dir.parentFile
    }
    return java.io.File(".mcplus/account.json").absoluteFile
}

// ---------------------------------------------------------------- window

private fun windowCommand(args: List<String>) {
    mcplus.app.gl.Settings.load()
    loadLanguage()
    // `--open x,y,z` — проверка контейнеров; `--debug` и `--tab` — снимки отладки и табло.
    var openAt: Triple<Int, Int, Int>? = null
    var chestOpenAt: Triple<Int, Int, Int>? = null
    var debug = false
    var showTab = false
    /** Текст для проверки подсказок команд: открыть чат и запросить продолжение. */
    var suggestText: String? = null
    var startAdvancements = false
    /** Взять первое невыполненное достижение под отслеживание (`--track`). */
    var trackAtStart = false
    /** На этом кадре правый клик по ближайшему мобу: проверка поводка (`--leash`). */
    var leashAtFrame = -1
    var useItemAtFrame = -1
    /** Кадр, на котором открыть торговлю у ближайшего жителя. */
    var tradeAtFrame = -1
    var captureAfterUseSeconds: Double? = null
    var heldSlotAtStart = -1
    var captureAfterSoundSeconds: Double? = null
    var respawnAtStart = false
    var particleDemo = false
    var mobDemo = false
    var skinFile: String? = null
    var skinSlim = false
    var startStatistics = false
    var startRecipeBook = false
    /** Проверка без мыши: имя результата, который надо скрафтить из книги. */
    var startCraft: String? = null
    /** Проверка без мыши: открыть книгу из руки (`--book`). */
    var startBook = false
    /** Печатать каждое проигранное событие звука (`--sound-log`). */
    var soundLog = false
    /** Печатать отчёт: сколько раз пришёл каждый play-пакет (`--protocol-report`). */
    var protocolReport = false
    /** Каталог для золотых тел пакетов (`--packet-dump`). */
    var packetDumpDir: String? = null
    /** Идти вперёд всё время (`--walk`): второй клиент для проверки чужих шагов. */
    var walkForever = false
    /** Нарисовать пробные поршни перед камерой (--piston): сервер их не выдвигает. */
    var pistonDemo = false
    /** Нарисовать пробные значки на карте (--map): живых меток на сервере нет. */
    var mapDemo = false
    /** Страница, на которой открыть книгу. */
    var startBookPage = 1
    /** Проверка без рук: переименовать предмет в открытой наковальне. */
    var renameAfterOpen: String? = null
    var pauseAtStart = false
    var cameraModeAtStart = 0
    var pitchAtStart: Float? = null
    var yawAtStart: Float? = null
    var captureAfterSeconds: Double? = null
    var noMenu = false
    var menuShot: String? = null
    var menuSettings = false
    var menuAuto = false
    val pass = ArrayList<String>(args.size)
    var index = 0
    while (index < args.size) {
        when (args[index]) {
            "--open" -> openAt = parsePosition(args.getOrNull(++index) ?: fail("--open требует x,y,z"))
            "--chest-open" -> chestOpenAt =
                parsePosition(args.getOrNull(++index) ?: fail("--chest-open требует x,y,z"))
            "--debug" -> debug = true
            "--walk" -> walkForever = true
            "--piston" -> pistonDemo = true
            "--map" -> mapDemo = true
            "--sound-log" -> soundLog = true
            "--protocol-report" -> protocolReport = true
            "--packet-dump" -> packetDumpDir = args.getOrNull(++index) ?: fail("--packet-dump ждёт каталог")
            "--tab" -> showTab = true
            "--suggest" -> suggestText = args.getOrNull(++index) ?: fail("--suggest ждёт текст")
            "--advancements" -> startAdvancements = true
            "--track" -> trackAtStart = true
            "--leash" -> leashAtFrame = args.getOrNull(++index)?.toIntOrNull() ?: 1200
            "--statistics" -> startStatistics = true
            "--recipes" -> startRecipeBook = true
            "--craft" -> startCraft = args.getOrNull(++index) ?: fail("--craft ждёт имя результата")
            "--book" -> {
                startBook = true
                // Необязательный номер страницы: "--book 2".
                args.getOrNull(index + 1)?.toIntOrNull()?.let {
                    startBookPage = it
                    index++
                }
            }
            "--rename" -> renameAfterOpen = args.getOrNull(++index) ?: fail("--rename ждёт имя")
            "--use-item" -> useItemAtFrame =
                args.getOrNull(++index)?.toIntOrNull() ?: fail("--use-item ждёт номер кадра")
            "--trade" -> tradeAtFrame =
                args.getOrNull(++index)?.toIntOrNull() ?: fail("--trade ждёт номер кадра")
            "--after-use" -> captureAfterUseSeconds =
                args.getOrNull(++index)?.toDoubleOrNull() ?: fail("--after-use ждёт секунды")
            "--held" -> heldSlotAtStart =
                (args.getOrNull(++index)?.toIntOrNull() ?: fail("--held ждёт номер 1..9")) - 1
            "--after-sound" -> captureAfterSoundSeconds =
                args.getOrNull(++index)?.toDoubleOrNull() ?: fail("--after-sound ждёт секунды")
            "--respawn" -> respawnAtStart = true
            "--particles" -> particleDemo = true
            "--mobs" -> mobDemo = true
            "--pause" -> pauseAtStart = true
            "--third" -> cameraModeAtStart = 1
            "--skin" -> skinFile = args.getOrNull(++index) ?: fail("--skin ждёт путь к PNG")
            "--slim" -> skinSlim = true
            "--no-menu" -> noMenu = true
            "--menu-auto" -> menuAuto = true
            "--menu-settings" -> menuSettings = true
            "--menu-shot" -> menuShot = args.getOrNull(++index) ?: fail("--menu-shot ждёт путь")
            "--pitch" -> pitchAtStart =
                args.getOrNull(++index)?.toFloatOrNull() ?: fail("--pitch ждёт число градусов")
            "--yaw" -> yawAtStart =
                args.getOrNull(++index)?.toFloatOrNull() ?: fail("--yaw ждёт число градусов")
            "--after" -> captureAfterSeconds =
                args.getOrNull(++index)?.toDoubleOrNull() ?: fail("--after ждёт число секунд")
            else -> pass += args[index]
        }
        index++
    }
    val options = parseLoginArgs(pass) ?: return
    val size = options.chunks.coerceIn(3, 21)
    val radius = (size - 1) / 2
    // Без явного адреса и без демо игра начинается с главного меню, как в ванили.
    val target = when {
        menuShot != null -> {
            mcplus.app.gl.MainMenu.run(
                mcplus.app.gl.Settings.serverAddress,
                java.io.File(menuShot),
                openSettings = menuSettings,
            )
            return
        }
        menuAuto -> {
            val chosen = mcplus.app.gl.MainMenu.run(
                mcplus.app.gl.Settings.serverAddress,
                autoPlayFrames = 30,
            ) ?: return
            mcplus.app.gl.Settings.serverAddress = chosen
            mcplus.app.gl.Settings.save()
            chosen
        }
        options.demo || noMenu -> options.target ?: DEFAULT_TARGET
        options.target != null -> options.target
        else -> {
            val chosen = mcplus.app.gl.MainMenu.run(mcplus.app.gl.Settings.serverAddress) ?: return
            mcplus.app.gl.Settings.serverAddress = chosen
            mcplus.app.gl.Settings.save()
            chosen
        }
    }
    val (host, port) = parseAddress(target)
    val blocks = findBlockTable(options.blocks)

    val session = connect(host, port, options)

    session.use {
        val collector = WorldCollector(it)
        val world = mcplus.net.World(collector.minY)
        val dimension = it.joinResult.joinGame.dimensionName
        val cache = mcplus.app.ChunkCache(worldCacheDirectory(host, port))

        // Нальём кэш в мир до ожидания сервера. Позиция игрока приходит вместе с чанками,
        // поэтому центр берётся из прошлой сессии; уточним его после сбора.
        fun seedCache(from: Pair<Int, Int>): Int {
            var added = 0
            for (body in cache.load(dimension, from.first, from.second, CACHE_RADIUS)) {
                runCatching {
                    val reader = mcplus.protocol.ByteReader(body)
                    val chunkX = reader.readInt()
                    val chunkZ = reader.readInt()
                    if (world.isLoaded(chunkX, chunkZ)) return@runCatching
                    val column = world.addChunkRaw(body, collector.chunkSections)
                    for (entity in column.blockEntities) {
                        it.signs.accept(entity.x, entity.y, entity.z, entity.tag)
                    }
                    added++
                }
            }
            return added
        }

        val savedCenter = cache.lastCenter(dimension)
        var seeded = savedCenter?.let { seedCache(it) } ?: 0

        // Only a small area is awaited; the rest streams in while the window is open.
        // Everything else read meanwhile is replayed into the client: the server announces
        // entities and the player list once, and those packets must not be thrown away.
        val replay = ArrayList<mcplus.protocol.Packet>()
        collector.collect(world, maxChunks = 25, durationMs = 1_500) { packet ->
            replay += packet
        }
        if (world.chunkCount == 0) fail("Сервер не прислал ни одного чанка за отведённое время")

        val position = it.playerPosition
        val centerChunkX = if (position != null) floor(position.x / 16.0).toInt() else 0
        val centerChunkZ = if (position != null) floor(position.z / 16.0).toInt() else 0
        if (savedCenter != null && (savedCenter.first != centerChunkX || savedCenter.second != centerChunkZ)) {
            seeded += seedCache(centerChunkX to centerChunkZ)
        }
        if (seeded > 0) println("Из кэша мира: $seeded чанков")

        println("Профиль: ${it.joinResult.profile.name} (${it.joinResult.profile.uuid})")
        packetDumpDir?.let { dir -> it.packetDumpDir = java.io.File(dir) }

        GlView.run(
            world = world,
            blocks = blocks,
            centerChunkX = centerChunkX,
            centerChunkZ = centerChunkZ,
            radiusChunks = radius,
            captureAfterFrames = options.frames,
            captureTo = options.output?.let { java.io.File(it) },
            hidden = options.hidden,
            minecraftDirectory = options.minecraft?.let { java.io.File(it) },
            session = it,
            demo = options.demo,
            walkForever = walkForever,
            pistonDemo = pistonDemo,
            mapDemo = mapDemo,
            soundLog = soundLog,
            meshThreads = options.threads,
            replay = replay,
            openAt = openAt,
            chestOpenAt = chestOpenAt,
            debug = debug,
            showTab = showTab,
            suggestText = suggestText,
            startAdvancements = startAdvancements,
            trackAtStart = trackAtStart,
            leashAtFrame = leashAtFrame,
            startStatistics = startStatistics,
            startRecipeBook = startRecipeBook,
            startCraft = startCraft,
            startBook = startBook,
            startBookPage = startBookPage,
            startInventory = options.inventory,
            hoverAt = options.hover,
            renameAfterOpen = renameAfterOpen,
            useItemAtFrame = useItemAtFrame,
            tradeAtFrame = tradeAtFrame,
            captureAfterUseSeconds = captureAfterUseSeconds,
            heldSlotAtStart = heldSlotAtStart,
            captureAfterSoundSeconds = captureAfterSoundSeconds,
            respawnAtStart = respawnAtStart,
            particleDemo = particleDemo,
            mobDemo = mobDemo,
            skinFile = skinFile,
            skinSlim = skinSlim,
            pauseAtStart = pauseAtStart,
            cameraModeAtStart = cameraModeAtStart,
            pitchAtStart = pitchAtStart,
            yawAtStart = yawAtStart,
            captureAfterSeconds = captureAfterSeconds,
            entityTypes = findEntityTable(),
            itemTable = findItemTable(),
            particleTable = findParticleTable().also { mcplus.net.ParticleTable.active = it },
            soundEvents = findSoundEventTable(),
            consumables = findConsumables(),
            villagerTable = findVillagerTable(),
            statsTable = findStatsTable(),
        )

        // The window is gone by now; if the server kicked us, say so instead of ending
        // silently — a bare console window closing looks exactly like a crash.
        val savedChunks = cache.save(
            dimension,
            it.playerPosition?.let { pos -> floor(pos.x / 16.0).toInt() } ?: 0,
            it.playerPosition?.let { pos -> floor(pos.z / 16.0).toInt() } ?: 0,
            world.rawChunks(),
        )
        println("Кэш мира: $savedChunks чанков ($dimension)")

        if (protocolReport) println(it.packetReport())
    println("Карт получено: ${session?.maps?.size ?: 0}")

        val closedByServer = it.closedByServer
        val reason = it.closeReason
        if (closedByServer && reason != null) {
            CrashReport.report("Соединение с сервером прервано", reason)
        }
    }
}

// ---------------------------------------------------------------- shared

private class LoginOptions(
    val target: String?,
    val name: String,
    val protocol: Int,
    val verbose: Boolean,
    val chunks: Int,
    val blocks: String?,
    val online: Boolean,
    val output: String?,
    val frames: Int,
    val hidden: Boolean,
    val minecraft: String?,
    val demo: Boolean,
    val threads: Int,
    val seconds: Int,
    /** (world) position to report the server's block at. */
    val at: Triple<Int, Int, Int>?,
    /** (window) открыть инвентарь сразу: проверка подсказок под предметом. */
    val inventory: Boolean,
    /** (window) точка, где держать курсор на снимке (пиксели кадра). */
    val hover: Pair<Int, Int>?,
)

private fun parseLoginArgs(args: List<String>): LoginOptions? {
    var target: String? = null
    var name = "mcplus"
    var protocol = StatusClient.PROTOCOL_VERSION
    var verbose = false
    var chunks = 3
    var blocks: String? = null
    var online = false
    var output: String? = null
    var frames = 0
    var hidden = false
    var minecraft: String? = null
    var demo = false
    var threads = 0
    var seconds = 20
    var at: Triple<Int, Int, Int>? = null
    var inventory = false
    var hover: Pair<Int, Int>? = null

    var index = 0
    while (index < args.size) {
        when (val arg = args[index]) {
            "--name" -> name = args.getOrNull(++index) ?: fail("--name требует значение")
            "--protocol" -> protocol = args.getOrNull(++index)?.toIntOrNull() ?: fail("--protocol требует число")
            "--chunks" -> chunks = args.getOrNull(++index)?.toIntOrNull() ?: fail("--chunks требует число")
            "--blocks" -> blocks = args.getOrNull(++index) ?: fail("--blocks требует путь")
            "--out" -> output = args.getOrNull(++index) ?: fail("--out требует путь")
            "--frames" -> frames = args.getOrNull(++index)?.toIntOrNull() ?: fail("--frames требует число")
            "--hidden" -> hidden = true
            "--minecraft" -> minecraft = args.getOrNull(++index) ?: fail("--minecraft требует путь")
            "--demo" -> demo = true
            "--threads" -> threads = args.getOrNull(++index)?.toIntOrNull() ?: fail("--threads требует число")
            "--seconds" -> seconds = args.getOrNull(++index)?.toIntOrNull() ?: fail("--seconds требует число")
            "--at" -> at = parsePosition(args.getOrNull(++index) ?: fail("--at требует x,y,z"))
            "--online" -> online = true
            "--verbose" -> verbose = true
            "--inventory" -> inventory = true
            "--hover" -> hover = parseScreenPoint(args.getOrNull(++index) ?: fail("--hover ждёт x,y"))
            "--help", "-h" -> { printUsage(); return null }
            else -> if (target == null) target = arg else fail("Лишний аргумент: $arg")
        }
        index++
    }
    return LoginOptions(
        target, name, protocol, verbose, chunks, blocks, online, output,
        frames, hidden, minecraft, demo, threads, seconds, at, inventory, hover,
    )
}

/** Parses `x,y` for `--hover`: точка в пикселях кадра. */
private fun parseScreenPoint(text: String): Pair<Int, Int> {
    val parts = text.split(',').map { it.trim().toIntOrNull() }
    if (parts.size != 2 || parts.any { it == null }) fail("--hover ждёт два числа: x,y")
    return parts[0]!! to parts[1]!!
}

/** Parses `x,y,z` for `--at`. */
private fun parsePosition(text: String): Triple<Int, Int, Int> {
    val parts = text.split(',').map { it.trim().toIntOrNull() }
    if (parts.size != 3 || parts.any { it == null }) fail("--at ждёт три числа: x,y,z")
    return Triple(parts[0]!!, parts[1]!!, parts[2]!!)
}

/**
 * Где искать сгенерированную таблицу: рядом с исходниками, рядом с jar и рядом с exe.
 *
 * `data/` не лежит в jar: таблицы генерируются из данных игры. Поэтому запуск из
 * репозитория ищет их в `data/`, а собранный exe — в `data/` рядом с `app/ultracraft.jar`.
 */
private fun tableCandidates(name: String): List<java.io.File> {
    val roots = LinkedHashSet<java.io.File>()
    roots += java.io.File(".")
    roots += java.io.File("..")
    roots += java.io.File("../..")
    runCatching {
        // Класс этого файла: по нему видно, откуда запущен клиент — из классов или из jar.
        val location = Class.forName("mcplus.app.MainKt").protectionDomain.codeSource.location
        if (location != null) {
            val jar = java.io.File(location.toURI())
            val dir = if (jar.isDirectory) jar else jar.parentFile
            if (dir != null) {
                roots += dir
                roots += dir.parentFile
                dir.parentFile?.parentFile?.let { roots += it }
            }
        }
    }
    return roots.filterNotNull().map { java.io.File(it, "data/$name") }
}

/**
 * The block table is generated from the game's own data (see tools/build-block-table.js),
 * so it is not part of the repository and is searched for next to the sources.
 */
private fun findBlockTable(explicit: String?): BlockTable {
    val candidates = buildList {
        explicit?.let { add(java.io.File(it)) }
        addAll(tableCandidates("blocks-777.tsv"))
    }
    val file = candidates.firstOrNull { it.isFile }
        ?: fail(
            "Не найдена таблица блоков. Сгенерируй её:\n" +
                "  1) java -DbundlerMainClass=net.minecraft.data.Main -jar tools/server/server.jar --reports\n" +
                "  2) node tools/build-block-table.js",
        )
    return BlockTable.load(file)
}

/**
 * Item names for the numbers on the wire, generated with `tools/build-item-table.js`.
 *
 * A missing table is not fatal: the client still works, item ids simply stay numbers.
 */
private fun findItemTable(explicit: String? = null): mcplus.net.ItemTable {
    val candidates = buildList {
        explicit?.let { add(java.io.File(it)) }
        addAll(tableCandidates("items-777.tsv"))
    }
    val file = candidates.firstOrNull { it.isFile }
    if (file == null) {
        System.err.println("Нет таблицы предметов (data/items-777.tsv): имена вещей будут номерами.")
        return mcplus.net.ItemTable.EMPTY
    }
    return mcplus.net.ItemTable.load(file)
}

/**
 * Effect names for the numbers on the wire, generated with `tools/build-effect-table.js`.
 *
 * A missing table is not fatal: the client still works, effect icons simply do not appear
 * (the id is unknown, so there is no texture file to load).
 */
/** Палитра карт: цвета встроены в игру, таблица выгружается из jar. */
private fun findMapColors(): mcplus.net.MapColors {
    val file = tableCandidates("map-colors-777.tsv").firstOrNull { it.isFile }
        ?: return mcplus.net.MapColors.EMPTY
    return mcplus.net.MapColors.load(file)
}

private fun findEffectTable(explicit: String? = null): mcplus.net.EffectTable {
    val candidates = buildList {
        explicit?.let { add(java.io.File(it)) }
        addAll(tableCandidates("effects-777.tsv"))
    }
    val file = candidates.firstOrNull { it.isFile }
    if (file == null) {
        System.err.println("Нет таблицы эффектов (data/effects-777.tsv): иконки зелий рисоваться не будут.")
        return mcplus.net.EffectTable.EMPTY
    }
    return mcplus.net.EffectTable.load(file)
}

/**
 * Item numbers that are not on the wire: armour points and max damage.
 *
 * Generated with `tools/build-item-stats.js`. A missing table is not fatal: armour is simply
 * not shown, everything else keeps working.
 */
private fun findItemStats(explicit: String? = null): mcplus.net.ItemStats {
    val candidates = buildList {
        explicit?.let { add(java.io.File(it)) }
        addAll(tableCandidates("item-stats-777.tsv"))
    }
    val file = candidates.firstOrNull { it.isFile }
    if (file == null) {
        System.err.println("Нет таблицы брони (data/item-stats-777.tsv): броня не будет показываться.")
        return mcplus.net.ItemStats.EMPTY
    }
    return mcplus.net.ItemStats.load(file)
}

/** Names for menu ids, generated with `tools/build-menu-table.js`. */
private fun findMenuTable(explicit: String? = null): mcplus.net.MenuTable {
    val candidates = buildList {
        explicit?.let { add(java.io.File(it)) }
        addAll(tableCandidates("menus-777.tsv"))
    }
    val file = candidates.firstOrNull { it.isFile }
    if (file == null) {
        System.err.println("Нет таблицы меню (data/menus-777.tsv): типы контейнеров будут номерами.")
        return mcplus.net.MenuTable.EMPTY
    }
    return mcplus.net.MenuTable.load(file)
}

/** Entity type names for `Spawn Entity`, generated with `tools/build-entity-table.js`. */
private fun findEntityTable(explicit: String? = null): mcplus.net.EntityTable {
    val candidates = buildList {
        explicit?.let { add(java.io.File(it)) }
        addAll(tableCandidates("entities-777.tsv"))
    }
    val file = candidates.firstOrNull { it.isFile }
    if (file == null) {
        System.err.println("Нет таблицы сущностей (data/entities-777.tsv): мобы будут коробками.")
        return mcplus.net.EntityTable.EMPTY
    }
    return mcplus.net.EntityTable.load(file)
}

/** Particle type names for `Level Particles`, generated with `tools/build-particle-table.js`. */
private fun findParticleTable(): mcplus.net.ParticleTable {
    val file = tableCandidates("particles-777.tsv").firstOrNull { it.isFile }
        ?: return mcplus.net.ParticleTable.EMPTY
    return mcplus.net.ParticleTable.load(file)
}

/** Климаты и профессии жителей, сгенерированы `tools/build-villager-table.js`. */
private fun findVillagerTable(): mcplus.net.VillagerTable {
    val file = tableCandidates("villager-777.tsv").firstOrNull { it.isFile }
        ?: return mcplus.net.VillagerTable.EMPTY
    return mcplus.net.VillagerTable.load(file)
}

/** Имена видов статистики, сгенерированы `tools/build-stats-table.js`. */
private fun findStatsTable(): mcplus.net.StatsTable {
    val file = tableCandidates("stats-777.tsv").firstOrNull { it.isFile }
        ?: return mcplus.net.StatsTable.EMPTY
    return mcplus.net.StatsTable.load(file)
}

/** Sound event names for `Sound`/`Entity Sound`, generated with `tools/sound-ids.java`. */
private fun findSoundEventTable(): mcplus.net.SoundEventTable {
    val file = tableCandidates("sound-events-777.tsv").firstOrNull { it.isFile }
        ?: return mcplus.net.SoundEventTable.EMPTY
    val table = mcplus.net.SoundEventTable.load(file)
    if (table.size == 0) {
        System.err.println("Таблица звуков пуста (data/sound-events-777.tsv): звуки сервера молчат.")
    }
    return table
}

/** Предметы с анимацией использования, сгенерированы `tools/build-consumable-table.js`. */
private fun findConsumables(): mcplus.net.Consumables {
    val file = tableCandidates("consumables-777.tsv").firstOrNull { it.isFile }
        ?: return mcplus.net.Consumables.EMPTY
    return mcplus.net.Consumables.load(file)
}

/** Data component names for item patches, generated with `tools/build-component-table.js`. */
private fun findComponentTable(): mcplus.net.ComponentTable {
    val file = tableCandidates("components-777.tsv").firstOrNull { it.isFile }
        ?: return mcplus.net.ComponentTable.EMPTY
    return mcplus.net.ComponentTable.load(file)
}

/** Имена атрибутов для компонента `attribute_modifiers`, сгенерированы из отчёта регистров. */
private fun findAttributeTable(): mcplus.net.AttributeTable {
    val file = tableCandidates("attributes-777.tsv").firstOrNull { it.isFile }
        ?: return mcplus.net.AttributeTable.EMPTY
    return mcplus.net.AttributeTable.load(file)
}

/** Цвета и эффекты зелий: реестры зелий и эффектов клиенту не присылаются, таблица из jar. */
private fun findPotionTable(): mcplus.net.PotionTable {
    val file = tableCandidates("potions-777.tsv").firstOrNull { it.isFile }
        ?: return mcplus.net.PotionTable.EMPTY
    return mcplus.net.PotionTable.load(file)
}

/** Имена блоков реестра: нужны допускам режима приключений (`can_place_on`). */
private fun findBlockRegistryTable(): mcplus.net.BlockRegistryTable {
    val file = tableCandidates("blocks-registry-777.tsv").firstOrNull { it.isFile }
        ?: return mcplus.net.BlockRegistryTable.EMPTY
    return mcplus.net.BlockRegistryTable.load(file)
}

/**
 * Строки игры для ключей перевода (`advancements.story.mine_stone.title` и подобных).
 * Файл лежит в jar установленного клиента; если его нет — остаются встроенные переводы,
 * а незнакомые ключи показываются как есть.
 */
private fun loadLanguage() {
    // Язык интерфейса русский, поэтому имена предметов и эффектов берём из ru_ru: с en_us в
    // подсказках были бы "Diamond Pickaxe" при русском остальном тексте. В jar установки
    // лежит только en_us, остальные языки скачаны в assets/objects — отсюда и второй путь.
    var language = "ru_ru"
    var bytes = mcplus.app.gl.GameFiles.readBytes(
        null,
        "assets/minecraft/lang/ru_ru.json",
    ) ?: mcplus.app.gl.GameFiles.readAsset(null, "minecraft/lang/ru_ru.json")
    if (bytes == null) {
        language = "en_us"
        bytes = mcplus.app.gl.GameFiles.readBytes(
            null,
            "assets/minecraft/lang/en_us.json",
        )
    }
    val data = bytes ?: return
    runCatching {
        val root = kotlinx.serialization.json.Json.parseToJsonElement(data.toString(Charsets.UTF_8))
            .let { it as kotlinx.serialization.json.JsonObject }
        val texts = HashMap<String, String>(root.size)
        for ((key, value) in root) {
            val text = (value as? kotlinx.serialization.json.JsonPrimitive)?.content ?: continue
            texts[key] = text
        }
        mcplus.net.Language.load(texts)
        println("Строк перевода: ${texts.size} ($language)")
    }.onFailure { println("Языковой файл не прочитан: ${it.message}") }
}

/**
 * Где лежит кэш чанков для этого сервера: `.mcplus/world-cache/<host>_<port>`.
 *
 * Рядом с настройками (`resolveStoreFile`), а не в текущем каталоге: иначе запуск из
 * `app/` и из `dist/ultracraft/` писал бы разные кэши для одного и того же мира.
 */
private fun worldCacheDirectory(host: String, port: Int): java.io.File {
    val base = resolveStoreFile(null).parentFile ?: java.io.File(".mcplus")
    val slug = (host + "_" + port).replace(Regex("[^A-Za-z0-9_.-]"), "_")
    return java.io.File(java.io.File(base, "world-cache"), slug)
}

/** Радиус кэша в чанках: 13×13 вокруг игрока — это мгновенно видимые окрестности. */
private const val CACHE_RADIUS = 6

private fun connect(host: String, port: Int, options: LoginOptions): Session {
    // Разбор стеков читает компонент износа; таблица должна быть готова до первого пакета.
    mcplus.net.ComponentTable.active = findComponentTable()
    mcplus.net.AttributeTable.active = findAttributeTable()
    mcplus.net.BlockRegistryTable.active = findBlockRegistryTable()
    mcplus.net.PotionTable.active = findPotionTable()
    mcplus.net.MapColors.active = findMapColors()
    val account = if (options.online) loadAccount() else null
    val attempts = 3

    for (attempt in 1..attempts) {
        try {
            return MinecraftClient(
                host = host,
                port = port,
                username = account?.name ?: options.name,
                playerUuid = account?.uuid?.let { runCatching { java.util.UUID.fromString(it) }.getOrNull() },
                authenticator = account?.let { acc ->
                    ServerAuthenticator { serverHash ->
                        MinecraftSession.join(acc.accessToken, acc.undashedUuid, serverHash)
                    }
                },
                protocolVersion = options.protocol,
                log = if (options.verbose) { line -> println("  $line") } else { _ -> },
                itemTable = findItemTable(),
                effectTable = findEffectTable(),
                itemStats = findItemStats(),
                menuTable = findMenuTable(),
            ).join()
        } catch (e: ServerDisconnectException) {
            // The session server rate limits joins and propagates them lazily, so a fresh
            // join right after another one can be refused. Vanilla clients just try again.
            if (e.retryable && attempt < attempts) {
                println("  Сервер не подтвердил сессию у Mojang. Повтор через 5 секунд (${attempt + 1} из $attempts)")
                Thread.sleep(5_000)
                continue
            }
            fail(e.message ?: "Сервер закрыл соединение")
        } catch (e: EncryptionRequiredException) {
            fail(e.message ?: "Требуется вход через Microsoft")
        } catch (e: Exception) {
            fail("Не удалось войти на $host:$port — ${e.message ?: e::class.simpleName}")
        }
    }
    fail("Не удалось войти на $host:$port")
}

/** Reads the stored account, refreshing the token when needed. */
private fun loadAccount(): Account {
    val storeFile = resolveStoreFile(null)
    val store = AccountStore(storeFile)
    val config = AuthConfig(configFileFor(storeFile))

    val clientId = System.getenv("MCPLUS_CLIENT_ID") ?: config.clientId() ?: ""
    val tenant = System.getenv("MCPLUS_TENANT") ?: config.tenant()
    val manager = AuthManager(clientId, store, tenant)

    val account = try {
        manager.silentLogin()
    } catch (e: AuthException) {
        fail("Не удалось обновить сессию: ${e.message}\nВыполни \u00ABmcplus login\u00BB заново.")
    }
    return account ?: fail("Нет сохранённой учётной записи. Сначала выполни: mcplus login")
}

private fun configFileFor(storeFile: java.io.File): java.io.File =
    java.io.File(storeFile.parentFile ?: java.io.File("."), "config.json")

private fun printRows(rows: List<Pair<String, String>>) {
    val width = rows.maxOf { it.first.length }
    rows.forEach { (label, value) -> println("${label.padEnd(width)}  $value") }
}

private val LEGACY_FORMATTING = Regex("[\\u00A7][0-9a-fk-orx]", RegexOption.IGNORE_CASE)

/** Servers still embed legacy §-codes in the MOTD; the CLI shows plain text. */
private fun String.stripLegacyFormatting(): String = replace(LEGACY_FORMATTING, "").trim()

private fun parseAddress(text: String): Pair<String, Int> {
    val trimmed = text.trim()
    if (trimmed.startsWith("[")) {
        val close = trimmed.indexOf(']')
        if (close < 0) fail("Некорректный адрес: $text")
        val host = trimmed.substring(1, close)
        val port = trimmed.substring(close + 1).removePrefix(":").toIntOrNull() ?: 25565
        return host to port
    }
    val colon = trimmed.lastIndexOf(':')
    return if (colon > 0 && trimmed.indexOf(':') == colon) {
        val port = trimmed.substring(colon + 1).toIntOrNull()
            ?: fail("Некорректный порт в адресе: $text")
        trimmed.substring(0, colon) to port
    } else {
        trimmed to 25565
    }
}

private fun printUsage() {
    println(
        """
        mcplus — клиент Java Edition, который пока умеет разговаривать с сервером

        Использование:
          mcplus --version                          версия клиента и протокола
          mcplus [host[:port]]                      список игроков (Server List Ping)
          mcplus join [host[:port]] [--online]      войти на сервер (--name для offline)
          mcplus world [host[:port]] [--chunks N]   нарисовать карту мира текстом
          mcplus view [host[:port]] [--chunks N]    нарисовать мир картинкой (PNG)
          mcplus login [--client-id ID]             войти через Microsoft
          mcplus logout                             забыть сохранённую учётную запись
          mcplus ping [host[:port]] [--json]        то же, что и без команды
          mcplus window [host[:port]]               открыть окно и играть
          mcplus watch [host[:port]] [--seconds N]  наблюдать, какие сущности двигаются
          mcplus hud [host[:port]] [--seconds N]    здоровье, броня, эффекты и боссы (числа HUD)
          mcplus textures [блок]...                 какие текстуры игра ставит блоку
          mcplus container --at x,y,z [--click N]   открыть сундук/верстак и показать слоты
          mcplus chunkdump [host[:port]]            сохранить сырые пакеты чанков
          mcplus use [--slot N] [--seconds N]      нажать «использовать предмет» и показать еду/эффекты

        Флаги:
          --protocol N   версия протокола, по умолчанию 777
          --name Имя     имя игрока для offline-входа, по умолчанию mcplus
          --online       войти с учётной записью Microsoft (нужен mcplus login)
          --chunks N     размер карты в чанках, по умолчанию 3 (48 блоков)
          --threads N    потоков на сборку мешей, по умолчанию все ядра минус одно
          --hidden       окно без рамки (для снимков)
          --sound-log    печатать каждое проигранное событие звука
          --walk         идти вперёд всё время (проверка шагов вторым клиентом)
          --debug        отладочные строки F3 (FPS, координаты, чанки)
          --tab          список игроков по Tab
          --suggest TEXT открыть чат с текстом и запросить подсказки команд
          --advancements открыть экран достижений (клавиша L в игре)
          --track        отслеживать первое невыполненное достижение (клавиша J)
          --leash N      на кадре N правый клик по ближайшему мобу (проверка поводка)
          --recipes      открыть книгу рецептов (клавиша B в игре)
          --craft NAME   скрафтить из книги рецепт с таким результатом (проверка без мыши)
          --book [N]     открыть книгу из руки (страница N) — экран чтения без мыши
          --particles    нарисовать образцы частиц перед камерой (проверка без сервера)
          --mobs         нарисовать по одному мобу каждого семейства перед камерой
          --piston       нарисовать три пробных едущих поршня (сервер их не выдвигает)
          --map          нарисовать пробные значки на карте в руке (метка игрока и рамка)
    --skin PATH    свой скин из файла PNG (проверка рисования кожи без сети)
    --slim         скин из файла — тонкая модель рук (Алекс), без сети метаданных нет
    --use-item N   нажать «использовать предмет» на кадре N (проверка еды)
    --trade N      открыть торговлю у ближайшего жителя на кадре N
    --after-use N  снять снимок через N секунд после начала еды
    --held N       выбрать слот хотбара 1..9 после входа
    --after-sound N снять снимок через N секунд после первого субтитра
    --respawn      возродиться сразу после входа (если умер в прошлый раз)
          --yaw N, --pitch N  повернуть камеру для снимка (градусы)
          --open x,y,z   (window) кликнуть правой кнопкой по блоку — проверка контейнеров
          --inventory    (window) открыть инвентарь сразу — проверка подсказки под предметом
          --hover x,y    (window) держать курсор в точке кадра (для снимка подсказки)
          --frames N     выйти после N кадров, сохранив снимок в --out
          --demo         самопроверка: ломает и ставит блок, идёт вперёд
          --seconds N    (watch) сколько секунд наблюдать, по умолчанию 20
          --verbose      печатать каждый принятый пакет
          --json         (ping) вывести сырой JSON сервера

        Примеры:
          mcplus
          mcplus mc.hypixel.net
          mcplus join
          mcplus login
          mcplus world --chunks 5
          mcplus world play.example.com --online
        """.trimIndent(),
    )
}

/**
 * Какие текстуры игра ставит блоку на верх, низ и бок.
 *
 * У 600 блоков из 1286 (ступени, плиты, заборы, двери, факелы) нет файла с именем блока —
 * их текстуры берутся из моделей: `blockstates/<блок>.json` → `models/<модель>.json`. Команда
 * показывает, что именно нашлось, и работает без окна, поэтому годится для проверки.
 */
private fun texturesCommand(args: List<String>) {
    val directory = TextureAtlas.findMinecraftDirectory()
        ?: fail("Установка Minecraft не найдена: нужны versions/<id>/<id>.jar")
    val atlas = TextureAtlas.load(directory) ?: fail("Не удалось прочитать текстуры из установки игры")

    val names = args.ifEmpty {
        listOf("oak_stairs", "stone_slab", "oak_fence", "oak_door", "torch", "glass", "grass_block", "stone")
    }
    println("Атлас: ${atlas.source}, слоёв ${atlas.size}, из моделей ${atlas.appearances.size}")
    for (name in names) {
        val block = name.removePrefix("minecraft:")
        val faces = atlas.appearances[block]
        if (faces == null) {
            println("  $block: модели нет, текстура подбирается по имени")
            continue
        }
        fun texture(layer: Int) = atlas.namesByLayer.getOrNull(layer) ?: "слой $layer"
        println("  $block: верх ${texture(faces.top)}, низ ${texture(faces.bottom)}, бок ${texture(faces.side)}")
    }
}

/**
 * Открывает контейнер у блока и печатает, что в нём лежит.
 *
 * Нужна для проверки без окна: правый клик по сундуку — это `Use Item On`, а ответ сервера —
 * `Open Screen` и `Container Set Content`. `--click N` дополнительно кликает по слоту меню.
 */
private fun containerCommand(args: List<String>) {
    var at: Triple<Int, Int, Int>? = null
    var click: Int? = null
    var drag: List<Int>? = null
    var button = 0
    var quick = false
    var seconds = 2
    val rest = ArrayList<String>()
    var index = 0
    while (index < args.size) {
        when (args[index]) {
            "--at" -> at = parsePosition(args.getOrNull(++index) ?: fail("--at требует x,y,z"))
            "--click" -> click = args.getOrNull(++index)?.toIntOrNull() ?: fail("--click требует номер слота")
            "--drag" -> drag = (args.getOrNull(++index) ?: fail("--drag требует список слотов"))
                .split(',').map { it.trim().toIntOrNull() ?: fail("В --drag не число: $it") }
            "--button" -> button = args.getOrNull(++index)?.toIntOrNull() ?: fail("--button требует число")
            "--quick" -> quick = true
            "--seconds" -> seconds = args.getOrNull(++index)?.toIntOrNull() ?: fail("--seconds требует число")
            else -> rest += args[index]
        }
        index++
    }
    val position = at ?: fail("--at обязателен: к какому блоку кликать")
    val options = parseLoginArgs(rest) ?: return
    val (host, port) = parseAddress(options.target ?: DEFAULT_TARGET)

    connect(host, port, options).use { open ->
        // Без этого пакета сервер считает игрока ещё не загруженным и игнорирует
        // взаимодействия с блоками — в том числе правый клик по сундуку.
        open.send(mcplus.net.PlayerMovement.playerLoaded())
        open.drain(300)
        open.send(
            BlockInteraction.useItemOn(
                position.first, position.second, position.third, face = 1,
                cursorX = 0.5f, cursorY = 0.5f, cursorZ = 0.5f, sequence = 1,
            ),
        )
        open.drain(seconds * 1_000L)

        val container = open.container ?: fail("Контейнер не открылся: сервер не прислал Open Screen")
        println("Контейнер: ${container.type}, «${container.title}», слотов ${container.slotCount}")
        printContainer(open, container)

        if (click != null) {
            val action = if (quick) mcplus.net.ContainerInput.QUICK_MOVE else mcplus.net.ContainerInput.PICKUP
            open.clickSlot(click, button = button, input = action)
            open.drain(1_500)
            println("После клика по слоту $click (кнопка $button${if (quick) ", shift" else ""}):")
            printContainer(open, container)
        }
        // Перетаскивание распределяет предметы с курсора, поэтому идёт после клика.
        if (drag != null) {
            val slots = drag ?: emptyList()
            open.drag(slots)
            open.drain(1_500)
            println("После перетаскивания по слотам $slots:")
            printContainer(open, container)
        }
        open.closeContainer()
        open.drain(300)
    }
}

private fun printContainer(session: Session, container: mcplus.net.OpenContainer) {
    val inventory = session.inventory
    if (container.contents().isEmpty()) {
        println("  (пусто)")
    } else {
        for ((slot, stack) in container.contents()) {
            val where = if (slot >= container.playerStart) {
                if (slot < container.playerStart + 27) "инвентарь ${slot - container.playerStart}" else "хотбар ${slot - container.playerStart - 27}"
            } else {
                "контейнер $slot"
            }
            println("  $where: ${inventory.nameOf(stack) ?: "?"} × ${stack.count}")
        }
    }
    val cursor = inventory.nameOf(container.carriedOrNull())
    println("  курсор: ${cursor ?: "—"}")
}

private fun fail(message: String): Nothing {
    System.err.println(message)
    exitProcess(1)
}







/** Версия клиента и протокола: `--version` больше не уходит в ping как адрес сервера. */
private fun printVersion() {
    println("ultracraft (майн+) — клиент Java Edition для протокола " + mcplus.net.proto.Protocol777.PROTOCOL_VERSION)
    println("Java: " + System.getProperty("java.version") + ", " + System.getProperty("os.name"))
}


