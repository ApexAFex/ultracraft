package mcplus.net

import mcplus.net.proto.Protocol777
import mcplus.protocol.ByteReader
import mcplus.protocol.Packet
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * An entity the server told us about.
 *
 * Position is written by the network thread and read by the render thread, so fields are
 * volatile and interpolation happens on the render side from `target*`.
 */
class TrackedEntity(val id: Int, val uuid: UUID, val type: Int) {

    @Volatile
    var x: Double = 0.0
        private set

    @Volatile
    var y: Double = 0.0
        private set

    @Volatile
    var z: Double = 0.0
        private set

    @Volatile
    private var targetX: Double = 0.0

    @Volatile
    private var targetY: Double = 0.0

    @Volatile
    private var targetZ: Double = 0.0

    @Volatile
    var movedDistance: Double = 0.0
        private set

    /** Horizontal path length, used as the phase of the walk animation. */
    @Volatile
    var walkDistance: Double = 0.0
        private set

    /** Smoothed horizontal speed in blocks per second, the amplitude of the walk animation. */
    @Volatile
    var speed: Double = 0.0
        private set

    /** Facing, in protocol degrees: 0 looks along +Z, 90 along -X. */
    @Volatile
    var yaw: Float = 0f
        private set

    @Volatile
    var pitch: Float = 0f
        private set

    /**
     * Поворот головы отдельно от тела, в градусах протокола.
     *
     * Приходит пакетом `rotate_head` (0x55), когда моб поворачивает голову, не разворачиваясь
     * корпусом: так моб смотрит на игрока, стоя к нему боком. Пока пакета не было, голова
     * смотрит туда же, куда тело.
     */
    @Volatile
    var headYaw: Float = 0f
        private set

    /** Голова поворачивается отдельно: пришёл `rotate_head`. */
    @Volatile
    var headTracked: Boolean = false
        private set

    fun lookHead(yaw: Float) {
        if (yaw.isNaN()) return
        headYaw = yaw
        headTracked = true
    }

    /** Когда сущность в последний раз взмахнула рукой — для анимации. */
    @Volatile
    var swingStartNanos: Long = 0L
        private set

    /** Длительность взмаха в секундах: `swing_animation` приносит её в тиках. */
    @Volatile
    private var swingSeconds: Double = SWING_SECONDS

    fun swing(nowNanos: Long, durationTicks: Int = 0) {
        swingStartNanos = nowNanos
        swingSeconds = if (durationTicks > 0) durationTicks / 20.0 else SWING_SECONDS
    }

    /**
     * Импульс из `set_entity_motion` (0x67): скорость в блоках за тик.
     *
     * Клиент не считает физику мобов, но короткое предсказание на два тика делает
     * отбрасывание видимым сразу, а не через пакет перемещения. Следующий `move_entity_pos`
     * всё равно поправит позицию, поэтому ошибка не накапливается.
     */
    fun applyMotion(vx: Double, vy: Double, vz: Double) {
        if (vx.isNaN() || vy.isNaN() || vz.isNaN()) return
        targetX += (vx * MOTION_PREDICTION_TICKS).coerceIn(-2.0, 2.0)
        targetY += (vy * MOTION_PREDICTION_TICKS).coerceIn(-2.0, 2.0)
        targetZ += (vz * MOTION_PREDICTION_TICKS).coerceIn(-2.0, 2.0)
        movedDistance += kotlin.math.abs(vx) + kotlin.math.abs(vy) + kotlin.math.abs(vz)
    }

    /** Последний импульс: нужен проверкам без глаз. */
    @Volatile
    var lastMotion: Triple<Double, Double, Double> = Triple(0.0, 0.0, 0.0)
        private set

    fun rememberMotion(vx: Double, vy: Double, vz: Double) {
        lastMotion = Triple(vx, vy, vz)
    }

    /**
     * Вспышка урона: 1 сразу после удара, 0 через [HURT_SECONDS].
     *
     * В ванили `LivingEntity.hurtTime` — 10 тиков, то есть полсекунды; раньше у нас было
     * 0,3 с, и вспышка гасла в полтора раза быстрее игры.
     */
    @Volatile
    private var hurtAtNanos: Long = 0L

    fun hurt(nowNanos: Long, yaw: Float = Float.NaN) {
        hurtAtNanos = nowNanos
        if (!yaw.isNaN()) hurtYaw = yaw
    }

    /** С какой стороны пришёл удар, градусы: по нему ваниль наклоняет модель. */
    @Volatile
    var hurtYaw: Float = 0f
        private set

    fun hurtProgress(nowNanos: Long): Float {
        if (hurtAtNanos == 0L) return 0f
        val age = (nowNanos - hurtAtNanos) / 1_000_000_000.0
        return (1.0 - age / HURT_SECONDS).coerceIn(0.0, 1.0).toFloat()
    }

    companion object {
        /** Сколько длится красная вспышка урона: в ванили `hurtTime` = 10 тиков = 0,5 с. */
        const val HURT_SECONDS = 0.5
    }

    /** 0 — покой, 1 — взмах закончен. */
    fun swingProgress(nowNanos: Long): Float {
        if (swingStartNanos == 0L) return 0f
        val age = (nowNanos - swingStartNanos) / 1_000_000_000.0
        return (age / swingSeconds).coerceIn(0.0, 1.0).toFloat()
    }

    /** Поля `Set Entity Data`: номер поля → значение. */
    @Volatile
    private var meta: Map<Int, MetaEntry> = emptyMap()

    val metadata: Map<Int, MetaEntry> get() = meta

    /** Здоровье из метаданных живого существа (поле 9, float) или null. */
    val health: Float? get() = meta[HEALTH_FIELD]?.takeIf { it.type == 3 }?.number?.toFloat()

    /** Своё имя из метаданных, если сервер его дал. */
    val customName: String? get() = meta[NAME_FIELD]?.text?.trim()?.ifEmpty { null }

    /** Предмет выпавшей сущности (поле 8, тип «стек») или null. */
    val droppedItem: MetaEntry? get() = meta[DROPPED_ITEM_FIELD]?.takeIf { it.type == 7 }

    /**
     * Предмет в рамке: у `ItemFrame` своё поле, следующее за полем направления у
     * `HangingEntity`, поэтому номер 9, а не 8.
     */
    val frameItem: MetaEntry? get() = meta[FRAME_ITEM_FIELD]?.takeIf { it.type == 7 }

    /**
     * Данные жителя (тип 18: климат, профессия, уровень) или null.
     *
     * Номер поля у каждого класса свой и назначается при регистрации, поэтому ищем по типу
     * значения, а не по номеру поля. В 26.3 тип данных жителя — 18 (17 занят списком частиц).
     */
    val villagerData: MetaEntry? get() = meta.values.firstOrNull { it.type == VILLAGER_DATA_TYPE }

    /** Сколько живёт сфера опыта — поле 8 у `experience_orb`. */
    val orbValue: Int? get() = meta[ORB_VALUE_FIELD]?.takeIf { it.type == 1 }?.number?.toInt()

    /** Поза из метаданных: 5 — игрок крадётся (у остальных поза не важна). */
    val sneaking: Boolean
        get() = meta[POSE_FIELD]?.number?.toInt() == POSE_SNEAKING

    /**
     * Поводок: к кому привязана сущность (0 — не привязана).
     *
     * В 26.3 связь приходит отдельным пакетом `Set Entity Link` с двумя Int, а не полем
     * метаданных, как в старых версиях.
     */
    @Volatile
    var leashHolder: Int = 0
        private set

    /** Поставить или снять поводок: 0 в [holder] — отвязали. */
    fun applyLeash(holder: Int) {
        leashHolder = if (holder > 0) holder else 0
    }

    /** Экипировка из `Set Equipment`: номер слота → id предмета (0 — пусто). */
    private val equipment = ConcurrentHashMap<Int, Int>()

    fun equipmentItem(slot: Int): Int = equipment[slot] ?: 0

    fun applyEquipment(slot: Int, itemId: Int) {
        if (itemId > 0) equipment[slot] = itemId else equipment.remove(slot)
    }

    /**
     * Поля метаданных приходят по частям: сервер присылает только изменившиеся.
     *
     * Раньше карта заменялась целиком, и после любого обновления (например, здоровья)
     * пропадали редкие поля — общие флаги (огонь, невидимость), размер слизня, шерсть овцы.
     * Поэтому поля сливаются: новое значение перекрывает старое, остальные остаются.
     */
    fun applyMetadata(values: Map<Int, MetaEntry>) {
        if (values.isEmpty()) return
        val merged = HashMap(meta)
        merged.putAll(values)
        meta = merged
    }

    fun look(newYaw: Float, newPitch: Float) {
        // Byte-encoded rotations come in 1/256 turns; anything wildly out of range is a parse
        // mistake and would throw the model to a random direction.
        if (newYaw.isNaN() || newPitch.isNaN()) return
        yaw = newYaw
        pitch = newPitch
        // Повернулось тело — голова едет вместе с ним; отдельный поворот головы придёт
        // пакетом `rotate_head` уже после.
        headYaw = newYaw
    }

    fun place(nx: Double, ny: Double, nz: Double) {
        targetX = nx
        targetY = ny
        targetZ = nz
    }

    /** Applies a relative move; the delta is in blocks. */
    fun moveBy(dx: Double, dy: Double, dz: Double) {
        if (dx == 0.0 && dy == 0.0 && dz == 0.0) return
        targetX += dx
        targetY += dy
        targetZ += dz
        movedDistance += kotlin.math.abs(dx) + kotlin.math.abs(dy) + kotlin.math.abs(dz)
        walkDistance += kotlin.math.sqrt(dx * dx + dz * dz)
    }

    /** Eases the render position towards the server position. */
    fun interpolate(dtSeconds: Double) {
        // Snap on big jumps (teleports) instead of sliding across the map.
        val dx = targetX - x
        val dy = targetY - y
        val dz = targetZ - z
        val distance = kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)
        if (distance > 8.0) {
            x = targetX
            y = targetY
            z = targetZ
            speed = 0.0
            return
        }

        val factor = (dtSeconds * 10.0).coerceIn(0.0, 1.0)
        val beforeX = x
        val beforeZ = z
        x += dx * factor
        y += dy * factor
        z += dz * factor

        // The eased movement per frame is a good enough speed estimate for the limb swing, and
        // smoothing keeps the legs still when the packets stop arriving.
        if (dtSeconds > 1e-6) {
            val step = kotlin.math.sqrt((x - beforeX) * (x - beforeX) + (z - beforeZ) * (z - beforeZ))
            speed = speed * 0.85 + (step / dtSeconds) * 0.15
        }
    }
}

/** Keeps the set of entities the client knows about and feeds them movement packets. */
class EntityTracker(
    /** Печатать события сущностей (урон, смерть) — для живой проверки без глаз. */
    private val logEvents: Boolean = false,
) {

    /** Смерть моба: где и какой тип (`entity_event` = 3). Событие забирает рендер-поток. */
    class Death(val x: Double, val y: Double, val z: Double, val type: Int)

    /** Критический удар (`animate` = 4/5): где вспыхнули искры. */
    class Crit(val x: Double, val y: Double, val z: Double, val type: Int)

    /** Очередь критических ударов: частицы рисует рендер-поток. */
    val crits = java.util.concurrent.ConcurrentLinkedQueue<Crit>()

    /** Очередь смертей: мобы умерли, а частицы и звук надо нарисовать в рендер-потоке. */
    val deaths = java.util.concurrent.ConcurrentLinkedQueue<Death>()

    /** Сколько событий уже напечатано с hex (отладка). */
    private val eventDumps = java.util.concurrent.atomic.AtomicInteger()

    private val entities = ConcurrentHashMap<Int, TrackedEntity>()

    @Volatile
    var movementPackets: Int = 0
        private set

    /** Сколько импульсов (`set_entity_motion`) пришло: проверка без глаз. */
    @Volatile
    var motionPackets: Int = 0
        private set

    /** Сколько пакетов связи (поводков) пришло: по нему видно, работает ли путь. */
    @Volatile
    var linkPackets: Int = 0
        private set

    val count: Int get() = entities.size

    fun snapshot(): List<TrackedEntity> = entities.values.toList()

    /** Одна сущность по id: нужна звукам, которые приходят без координат. */
    fun byId(id: Int): TrackedEntity? = entities[id]

    /** Called once per frame on the render thread. */
    fun tick(dtSeconds: Double) {
        for (entity in entities.values) entity.interpolate(dtSeconds)
    }

    /** @return true when the packet belonged to entity tracking. */
    fun onPacket(packet: Packet): Boolean {
        when (packet.id) {
            Protocol777.Play.SPAWN_ENTITY -> {
                runCatching {
                    val reader = ByteReader(packet.body)
                    val id = reader.readVarInt()
                    val uuid = reader.readUuid()
                    val type = reader.readVarInt()
                    val x = reader.readDouble()
                    val y = reader.readDouble()
                    val z = reader.readDouble()
                    val entity = TrackedEntity(id, uuid, type)
                    entity.place(x, y, z)
                    // Поворот приходит в пакете спавна байтами (1/256 оборота). Без него
                    // картины и рамки не знали, к какой стене прикреплены.
                    if (reader.remaining >= 2) {
                        val yaw = (reader.readByte().toInt() and 0xFF) * 360f / 256f
                        val pitch = (reader.readByte().toInt() and 0xFF) * 360f / 256f
                        entity.look(yaw, pitch)
                    }
                    entity.interpolate(1.0)
                    entities[id] = entity
                }
                return true
            }

            Protocol777.Play.REMOVE_ENTITIES -> {
                runCatching {
                    val reader = ByteReader(packet.body)
                    repeat(reader.readVarInt()) { entities.remove(reader.readVarInt()) }
                }
                return true
            }

            Protocol777.Play.UPDATE_ENTITY_POSITION -> {
                runCatching { readRelativeMove(packet.body) }
                return true
            }

            Protocol777.Play.UPDATE_ENTITY_ROTATION -> {
                runCatching { readRotation(packet.body) }
                return true
            }

            /**
             * `rotate_head` (0x55): поворот только головы.
             *
             * Тело и голова в протоколе расходятся: `update_entity_rotation` крутит всё тело,
             * а этим пакетом сервер отдельно поворачивает голову — так моб смотрит на игрока,
             * стоя к нему боком. Без него все головы у нас смотрели строго вперёд.
             */
            Protocol777.Play.ROTATE_HEAD -> {
                runCatching {
                    val reader = ByteReader(packet.body)
                    val id = reader.readVarInt()
                    val yaw = reader.readByte().toInt() * TURN / 256f
                    entities[id]?.lookHead(yaw)
                }
                return true
            }

            Protocol777.Play.UPDATE_ENTITY_POSITION_ROTATION -> {
                runCatching { readRelativeMoveRotation(packet.body) }
                return true
            }

            Protocol777.Play.ENTITY_POSITION_SYNC -> {
                runCatching { applyPositionSync(readEntityPositionSync(packet.body)) }
                return true
            }

            Protocol777.Play.TELEPORT_ENTITY -> {
                runCatching { applyTeleport(readTeleportEntity(packet.body)) }
                return true
            }

            Protocol777.Play.SET_ENTITY_MOTION -> {
                runCatching {
                    val motion = readEntityMotion(packet.body)
                    entities[motion.id]?.apply {
                        rememberMotion(motion.velocityX, motion.velocityY, motion.velocityZ)
                        applyMotion(motion.velocityX, motion.velocityY, motion.velocityZ)
                    }
                    motionPackets++
                    if (logEvents && motionPackets <= 5) {
                        println(
                            "Импульс: id=${motion.id} %.2f, %.2f, %.2f".format(
                                motion.velocityX, motion.velocityY, motion.velocityZ,
                            ),
                        )
                    }
                }
                return true
            }

            Protocol777.Play.SWING_ANIMATION -> {
                // `swing_animation` (0x7B): id, рука, тип и длительность в тиках.
                runCatching {
                    val animation = readSwingAnimation(packet.body)
                    entities[animation.id]?.swing(System.nanoTime(), animation.duration)
                }
                return true
            }

            Protocol777.Play.SET_ENTITY_DATA -> {
                runCatching {
                    val (id, values) = readEntityMetadata(packet.body)
                    entities[id]?.applyMetadata(values)
                }
                return true
            }

            Protocol777.Play.SET_ENTITY_LINK -> {
                runCatching {
                    val reader = ByteReader(packet.body)
                    val leashed = reader.readInt()
                    val holder = reader.readInt()
                    linkPackets++
                    entities[leashed]?.applyLeash(holder)
                }
                return true
            }

            Protocol777.Play.HURT_ANIMATION -> {
                // `hurt_animation` (0x2B): VarInt id и float «откуда пришёл удар» в градусах.
                // Современные серверы шлют именно его, а не `entity_event` 2, поэтому без
                // разбора этого пакета урон на модели не показывался.
                runCatching {
                    val reader = ByteReader(packet.body)
                    val id = reader.readVarInt()
                    val yaw = reader.readFloat()
                    entities[id]?.hurt(System.nanoTime(), yaw)
                    if (logEvents) println("Анимация урона: id=$id угол=$yaw")
                }
                return true
            }

            Protocol777.Play.SET_EQUIPMENT -> {
                runCatching { readEquipment(packet.body) }
                return true
            }

            Protocol777.Play.ANIMATE -> {
                runCatching {
                    val reader = ByteReader(packet.body)
                    val id = reader.readVarInt()
                    val action = reader.readUnsignedByte()
                    // 0 — взмах правой рукой, 3 — левой; 4/5 — критический удар (искры),
                    // 2 — встал с кровати (у нас нет анимации сна, остаётся без эффекта).
                    if (action == 0 || action == 3) entities[id]?.swing(System.nanoTime())
                    if (action == 4 || action == 5) {
                        entities[id]?.let { crits += Crit(it.x, it.y + 0.9, it.z, it.type) }
                    }
                }
                return true
            }

            Protocol777.Play.ENTITY_EVENT -> {
                runCatching {
                    val reader = ByteReader(packet.body)
                    // В 26.3 идентификатор сущности здесь — **фиксированный int**, а не VarInt:
                    // `ClientboundEntityEventPacket` пишет `writeInt`, затем `writeByte`.
                    // Раньше читали VarInt, из-за чего каждый пакет давал `id=0 статус=0`
                    // (тело 5 байт: 00 00 0d ac 18 = id 3500, статус 24) — поэтому не работали
                    // ни вспышка урона, ни смерть моба.
                    val id = reader.readInt()
                    val status = reader.readUnsignedByte()
                    if (logEvents) {
                        // Первые несколько событий печатаем вместе с сырыми байтами: если
                        // разбор даёт нули, по hex видно, та ли это раскладка пакета.
                        if (eventDumps.getAndIncrement() < 4) {
                            println(
                                "Событие сущности: id=$id статус=$status известна=${entities[id] != null}" +
                                    ", байт ${packet.body.size}: " +
                                    packet.body.joinToString("") { "%02x".format(it) },
                            )
                        }
                    }
                    // 2 — получен урон: короткая красная вспышка на модели.
                    // 3 — смерть: в ванили на месте моба всплывают частицы «пуф», и играет
                    //     его звук смерти; рисует это рендер-поток, поэтому здесь только очередь.
                    if (status == 2) entities[id]?.hurt(System.nanoTime())
                    if (status == 3) {
                        entities[id]?.let { deaths += Death(it.x, it.y, it.z, it.type) }
                    }
                }
                return true
            }

            else -> return false
        }
    }

    /**
     * `Set Equipment` (0x68): номер сущности, затем пары «слот, предмет». Старший бит байта
     * слота означает «дальше есть ещё», младшие семь — номер слота (0 — основная рука).
     */
    private fun readEquipment(body: ByteArray) {
        val reader = ByteReader(body)
        val id = reader.readVarInt()
        val entity = entities[id] ?: return
        var guard = 0
        while (guard++ < 16) {
            val slotByte = reader.readByte().toInt() and 0xFF
            val slot = slotByte and 0x7F
            val stack = readMenuStackOrUnknown(reader)
            entity.applyEquipment(slot, stack?.itemId ?: 0)
            if (slotByte and 0x80 == 0) break
        }
    }

    /**
     * `move_entity_pos`: Properties is a bitfield — bit 0 is "on ground", the rest is the
     * number of movement steps. Deltas are fixed point with 12 fractional bits.
     */
    private fun readRelativeMove(body: ByteArray) {
        val reader = ByteReader(body)
        val id = reader.readVarInt()
        val properties = reader.readVarInt()
        val steps = properties ushr 1

        var dx = 0.0
        var dy = 0.0
        var dz = 0.0

        if (steps == 0) {
            dx = reader.readShort() / 4096.0
            dy = reader.readShort() / 4096.0
            dz = reader.readShort() / 4096.0
        } else {
            repeat(steps) {
                reader.readVarInt() // tick offset
                dx += reader.readShort() / 4096.0
                dy += reader.readShort() / 4096.0
                dz += reader.readShort() / 4096.0
            }
        }

        entities[id]?.moveBy(dx, dy, dz)
        movementPackets++
    }

    /** То же, что [readRelativeMove], плюс поворот: две восьмых-байта после смещений. */
    private fun readRelativeMoveRotation(body: ByteArray) {
        val reader = ByteReader(body)
        val id = reader.readVarInt()
        val properties = reader.readVarInt()
        val steps = properties ushr 1

        var dx = 0.0
        var dy = 0.0
        var dz = 0.0
        if (steps == 0) {
            dx = reader.readShort() / 4096.0
            dy = reader.readShort() / 4096.0
            dz = reader.readShort() / 4096.0
        } else {
            repeat(steps) {
                reader.readVarInt()
                dx += reader.readShort() / 4096.0
                dy += reader.readShort() / 4096.0
                dz += reader.readShort() / 4096.0
            }
        }
        val yaw = reader.readByte() * TURN / 256f
        val pitch = reader.readByte() * TURN / 256f
        entities[id]?.apply {
            moveBy(dx, dy, dz)
            look(yaw, pitch)
        }
        movementPackets++
    }

    /** `entity_position_sync`: path type 0 carries an absolute position and rotation. */
    /**
     * `teleport_entity`: позиция, скорость, поворот и набор флагов «относительно».
     *
     * Раньше здесь читался несуществующий `pathType`, и почти любой телепорт отбрасывался:
     * сущность (и чужой игрок) навсегда застревала там, где появилась. Формат 26.3:
     * `PositionMoveRotation` (три double позиции, три double скорости, два float поворота),
     * затем **int** с битами `Relative` и флаг «на земле».
     *
     * @see Relative: X=1, Y=2, Z=4, Y_ROT=8, X_ROT=16; DELTA_* касаются скорости.
     */
    /**
     * `teleport_entity` (0x80): применяет абсолютные или относительные поля.
     *
     * `Relative` — фиксированный int (не VarInt): так пишет `ClientboundTeleportEntityPacket`
     * (`Relative.SET_STREAM_CODEC` = `ByteBufCodecs.INT`). Проверено javap.
     */
    private fun applyTeleport(teleport: TeleportPlacement) {
        val entity = entities[teleport.id] ?: return
        val relatives = teleport.relatives
        val nextX = if (relatives and RELATIVE_X != 0) entity.x + teleport.x else teleport.x
        val nextY = if (relatives and RELATIVE_Y != 0) entity.y + teleport.y else teleport.y
        val nextZ = if (relatives and RELATIVE_Z != 0) entity.z + teleport.z else teleport.z
        val nextYaw = if (relatives and RELATIVE_YAW != 0) entity.yaw + teleport.yaw else teleport.yaw
        val nextPitch = if (relatives and RELATIVE_PITCH != 0) entity.pitch + teleport.pitch else teleport.pitch
        entity.place(nextX, nextY, nextZ)
        entity.look(nextYaw, nextPitch)
        movementPackets++
        if (logEvents) {
            println("Телепорт сущности: id=${teleport.id} → %.1f, %.1f, %.1f".format(nextX, nextY, nextZ))
        }
    }

    /** `entity_position_sync` (0x23): конечная точка пути, углы и «на земле». */
    private fun applyPositionSync(sync: PositionSync) {
        val entity = entities[sync.id] ?: return
        entity.place(sync.x, sync.y, sync.z)
        entity.look(sync.yaw, sync.pitch)
        movementPackets++
        if (logEvents) {
            println(
                "Синхронизация позиции: id=${sync.id} → %.1f, %.1f, %.1f%s".format(
                    sync.x, sync.y, sync.z, if (sync.stepped) " (шагами)" else "",
                ),
            )
        }
    }

    /** `entity_look`: only the facing changed, angles are 1/256 of a turn. */
    private fun readRotation(body: ByteArray) {        val reader = ByteReader(body)
        val id = reader.readVarInt()
        val yaw = reader.readByte() * TURN / 256f
        val pitch = reader.readByte() * TURN / 256f

        entities[id]?.look(yaw, pitch)
        movementPackets++
    }

    private companion object {
        /** Byte-encoded angles are parts of a full turn. */
        const val TURN = 360f

        // Биты набора `Relative` из 26.3: 1 << номер в перечислении.
        const val RELATIVE_X = 1
        const val RELATIVE_Y = 2
        const val RELATIVE_Z = 4
        const val RELATIVE_YAW = 8
        const val RELATIVE_PITCH = 16
    }
}

/** Номера полей `LivingEntity` в 26.x: имя и здоровье. */
private const val NAME_FIELD = 2
private const val HEALTH_FIELD = 9

/** Поле 8 — предмет для `item` и количество опыта для `experience_orb`. */
private const val DROPPED_ITEM_FIELD = 8
private const val FRAME_ITEM_FIELD = 9
private const val ORB_VALUE_FIELD = 8
private const val POSE_FIELD = 6
private const val POSE_SNEAKING = 5

/** Тип значения «данные жителя» в `Set Entity Data` (26.3): климат, профессия, уровень. */
private const val VILLAGER_DATA_TYPE = 18

/** Длительность взмаха рукой в секундах. */
private const val SWING_SECONDS = 0.3

/**
 * На сколько тиков вперёд применяется импульс визуально.
 *
 * Ванильный клиент двигает сущность импульсом каждый тик; мы показываем два тика сразу,
 * чтобы удар читался, а позиционные пакеты сервера затем поправляют цель.
 */
private const val MOTION_PREDICTION_TICKS = 2.0
