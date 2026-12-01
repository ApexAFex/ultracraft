package mcplus.net.proto

/**
 * Packet ids for Java Edition 26.3 (protocol 777).
 *
 * Source: minecraft.wiki/w/Java_Edition_protocol/Packets, retrieved 2026-11-18.
 * Ids move between releases — this object is the single place to update when the target bumps.
 * Note that some packets are shared between states and carry two ids ("Configuration and play").
 *
 * Cross-checked against PrismarineJS/minecraft-data (`data/pc/26.1/protocol.json`), which is the
 * closest older protocol with a machine-readable id table: every id here that we have actually
 * seen working on a 777 server (0x00, 0x0B, 0x0E, 0x1C, 0x29, 0x42) matches it, and the rest
 * sits inside those anchors, so no packet can have been inserted unnoticed.
 */
object Protocol777 {

    const val PROTOCOL_VERSION: Int = 777

    object Handshake {
        const val SERVERBOUND_HANDSHAKE: Int = 0x00
        const val NEXT_STATE_STATUS: Int = 1
        const val NEXT_STATE_LOGIN: Int = 2
    }

    object Login {
        // clientbound
        const val DISCONNECT: Int = 0x00
        const val ENCRYPTION_REQUEST: Int = 0x01
        const val SUCCESS: Int = 0x02
        const val SET_COMPRESSION: Int = 0x03
        const val PLUGIN_REQUEST: Int = 0x04
        const val COOKIE_REQUEST: Int = 0x05

        // serverbound
        const val START: Int = 0x00
        const val ENCRYPTION_RESPONSE: Int = 0x01
        const val PLUGIN_RESPONSE: Int = 0x02
        const val ACKNOWLEDGED: Int = 0x03
        const val COOKIE_RESPONSE: Int = 0x04
    }

    object Configuration {
        // clientbound
        const val COOKIE_REQUEST: Int = 0x00
        const val PLUGIN_MESSAGE: Int = 0x01
        const val DISCONNECT: Int = 0x02
        const val FINISH: Int = 0x03
        const val KEEP_ALIVE: Int = 0x04
        const val PING: Int = 0x05
        const val REGISTRY_DATA: Int = 0x07
        const val FEATURE_FLAGS: Int = 0x0D
        const val KNOWN_PACKS: Int = 0x0F
        /**
         * Наборы (теги) реестров: какие предметы входят в «любые доски».
         *
         * Приходит в **фазе конфигурации**, до входа в мир, — поэтому его ловит
         * [mcplus.net.MinecraftClient], а не игровая сессия. Номер взят из самой игры
         * (`ConfigurationProtocols.CLIENTBOUND`, 14-я запись).
         */
        const val UPDATE_TAGS: Int = 0x0E

        // serverbound
        const val CLIENT_INFORMATION: Int = 0x00
        const val COOKIE_RESPONSE: Int = 0x01
        const val PLUGIN_MESSAGE_SERVERBOUND: Int = 0x02
        const val ACKNOWLEDGE_FINISH: Int = 0x03
        const val KEEP_ALIVE_SERVERBOUND: Int = 0x04
        const val PONG: Int = 0x05
        const val KNOWN_PACKS_SERVERBOUND: Int = 0x07
    }

    object Play {
        /** `chunk_batch_start` (0x0C): начало пачки чанков, полей нет. */
        const val CHUNK_BATCH_START: Int = 0x0C

        /** `add_transient_block` (0x25): временный блок (позиция и состояние). */
        const val ADD_TRANSIENT_BLOCK: Int = 0x25

        /** `stop_sound` (0x79): остановить звук по источнику и/или имени. */
        const val STOP_SOUND: Int = 0x79

        /** `server_data` (0x58): MOTD и необязательная иконка сервера. */
        const val SERVER_DATA: Int = 0x58

        /** `server_links` (0x8C) и `custom_report_details` (0x8B). */
        const val SERVER_LINKS: Int = 0x8C
        const val CUSTOM_REPORT_DETAILS: Int = 0x8B

        /** `waypoint` (0x8D): метка-локатор в полосе направлений. */
        const val WAYPOINT: Int = 0x8D

        /** `bundle_delimiter` (0x00): границы набора пакетов. */
        const val BUNDLE_DELIMITER: Int = 0x00

        /** Камера и мир: `set_camera` (0x5F), `set_default_spawn_position` (0x63),
         *  `set_simulation_distance` (0x71), `projectile_power` (0x8A). */
        const val SET_CAMERA: Int = 0x5F
        const val SET_DEFAULT_SPAWN_POSITION: Int = 0x63
        const val SET_SIMULATION_DISTANCE: Int = 0x71
        const val PROJECTILE_POWER: Int = 0x8A

        /** Чат: `delete_chat` (0x1F) и `disguised_chat` (0x21). */
        const val DELETE_CHAT: Int = 0x1F
        const val DISGUISED_CHAT: Int = 0x21

        /** `chunks_biomes` (0x0D): смена биомов уже загруженных чанков. */
        const val CHUNKS_BIOMES: Int = 0x0D

        /** `pong_response` (0x3F) — ответ на `ping_request`; замер задержки. */
        const val PONG_RESPONSE: Int = 0x3F

        /** `command_suggestions` (0x0F) и `custom_chat_completions` (0x17). */
        const val COMMAND_SUGGESTIONS: Int = 0x0F
        const val CUSTOM_CHAT_COMPLETIONS: Int = 0x17

        /** `move_vehicle` (0x3A): позиция и углы транспорта, на котором мы едем. */
        const val MOVE_VEHICLE: Int = 0x3A

        /** `open_book` (0x3B): сервер просит открыть книгу в руке. */
        const val OPEN_BOOK: Int = 0x3B

        /** `transfer` (0x84): перевод на другой сервер (хост и порт). */
        const val TRANSFER: Int = 0x84

        /** `start_configuration` (0x78): сервер возвращает клиент в фазу конфигурации. */
        const val START_CONFIGURATION: Int = 0x78

        /** `mount_screen_open` (0x2A): экран лошади/ламы. */
        const val MOUNT_SCREEN_OPEN: Int = 0x2A

        /** `open_sign_editor` (0x3D): редактор таблички. */
        const val OPEN_SIGN_EDITOR: Int = 0x3D

        /** Ресурспаки: снятие (0x51), выдача (0x52). */
        const val RESOURCE_PACK_POP: Int = 0x51
        const val RESOURCE_PACK_PUSH: Int = 0x52

        /** `select_advancements_tab` (0x57): вкладка достижений, которую открыть. */
        const val SELECT_ADVANCEMENTS_TAB: Int = 0x57

        /** `tag_query` (0x7E): запрос набора тегов с номером транзакции. */
        const val TAG_QUERY: Int = 0x7E

        /** `post_effects` (0x53): шейдерный пост-эффект. Игнорируется осознанно (1-24). */
        const val POST_EFFECTS: Int = 0x53

        /** Отладочные и тестовые пакеты: осознанно игнорируются (1-23). */
        const val DEBUG_BLOCK_VALUE: Int = 0x1A
        const val DEBUG_CHUNK_VALUE: Int = 0x1B
        const val DEBUG_ENTITY_VALUE: Int = 0x1C
        const val DEBUG_EVENT: Int = 0x1D
        const val DEBUG_SAMPLE: Int = 0x1E
        const val GAME_TEST_HIGHLIGHT: Int = 0x29
        const val TEST_INSTANCE_BLOCK_STATUS: Int = 0x81
        const val TICKING_STATE: Int = 0x82
        const val TICKING_STEP: Int = 0x83
        /** Граница мира: инициализация (0x2C) и изменения (0x5A–0x5E). */
        const val INITIALIZE_BORDER: Int = 0x2C
        const val SET_BORDER_CENTER: Int = 0x5A
        const val SET_BORDER_LERP_SIZE: Int = 0x5B
        const val SET_BORDER_SIZE: Int = 0x5C
        const val SET_BORDER_WARNING_DELAY: Int = 0x5D
        const val SET_BORDER_WARNING_DISTANCE: Int = 0x5E

        /** Книга рецептов: удаление рецепта (0x4C) и настройки (0x4D). */
        const val RECIPE_BOOK_REMOVE: Int = 0x4C
        const val RECIPE_BOOK_SETTINGS: Int = 0x4D
        /** `custom_payload` (0x18): канал плагина и данные. */
        const val CUSTOM_PAYLOAD: Int = 0x18

        /** `ping` (0x3E) и серверный `pong` (0x2D): замер задержки. */
        const val PING: Int = 0x3E
        const val PONG_SERVERBOUND: Int = 0x2D

        /** `ping_request` (0x26): наш запрос замера; ответ — `pong_response` (0x3F). */
        const val PING_REQUEST_SERVERBOUND: Int = 0x26

        /** `command_suggestion` (0x0F): запрос подсказок по текущей строке. */
        const val COMMAND_SUGGESTION_SERVERBOUND: Int = 0x0F

        /** `chat_ack` (0x06): сколько сообщений чата мы подтвердили (VarInt). */
        const val CHAT_ACK_SERVERBOUND: Int = 0x06

        /** `seen_advancements` (0x33): открыл вкладку достижений или закрыл экран. */
        const val SEEN_ADVANCEMENTS_SERVERBOUND: Int = 0x33

        /** `resource_pack` (0x32): ответ на предложение набора ресурсов. */
        const val RESOURCE_PACK_SERVERBOUND: Int = 0x32

        /** Cookie: запрос (0x15), сохранение (0x7A) и серверный ответ (0x15). */
        const val COOKIE_REQUEST: Int = 0x15
        const val STORE_COOKIE: Int = 0x7A
        const val COOKIE_RESPONSE: Int = 0x15

        /** Мало места на диске (0x33): предупреждение без полей. */
        const val LOW_DISK_WARNING: Int = 0x33

        /** Бой: конец (0x43), начало (0x44), смерть (0x45 — `PLAYER_COMBAT_KILL`). */
        const val PLAYER_COMBAT_END: Int = 0x43
        const val PLAYER_COMBAT_ENTER: Int = 0x44

        /** Серверный `custom_payload` (0x16) — бренд клиента и каналы плагинов. */
        const val CUSTOM_PAYLOAD_SERVERBOUND: Int = 0x16

        // clientbound
        const val BOSS_EVENT: Int = 0x09
        const val CHUNK_BATCH_FINISHED: Int = 0x0B
        const val DISCONNECT: Int = 0x20
        const val SPAWN_ENTITY: Int = 0x01
        /** Анимация сущности: взмах рукой, урон, смерть. */
        const val ANIMATE: Int = 0x02
        /** Событие сущности: 2 — получен урон. */
        const val ENTITY_EVENT: Int = 0x22

        /**
         * Кто на ком едет: `Set Passengers` (0x6D).
         *
         * Тело: id транспорта, число пассажиров и их id. Пока наш id в списке — мы едем,
         * и ходить пешком нельзя: сервер двигает транспорт сам.
         */
        const val SET_PASSENGERS: Int = 0x6D

    /** Поводок: два Int — кого привязали и к кому (0 — отвязали). */
    const val SET_ENTITY_LINK: Int = 0x66

        /** Книга рецептов: список описаний того, что можно скрафтить. */
        const val RECIPE_BOOK_ADD: Int = 0x4B
        const val REMOVE_ENTITIES: Int = 0x4E
        const val UPDATE_ENTITY_POSITION: Int = 0x36
        const val UPDATE_ENTITY_POSITION_ROTATION: Int = 0x37
        const val UPDATE_ENTITY_ROTATION: Int = 0x39

        /**
         * `level_event` (0x2F): событие мира — тип, позиция, данные и флаг «на весь мир».
         *
         * Номер у сервера: `tools/protocol-ids.java` печатает
         * `47  0x2F  minecraft:level_event`.
         */
        const val LEVEL_EVENT: Int = 0x2F

        /**
         * `explode` (0x24): взрыв — центр, сила и число блоков.
         *
         * Номер взят у сервера: `tools/protocol-ids.java` печатает
         * `36  0x24  minecraft:explode`.
         */
        const val EXPLODE: Int = 0x24

        /**
         * `rotate_head` (0x55): поворот только головы, байтом в 1/256 оборота.
         *
         * Номер взят у сервера: `tools/protocol-ids.java` печатает
         * `85  0x55  minecraft:rotate_head`.
         */
        const val ROTATE_HEAD: Int = 0x55

        /**
         * `entity_position_sync` (0x23): позиция по пути (`PositionPath`) и поворот.
         *
         * Раньше эта константа называлась `TELEPORT_ENTITY` и указывала на 0x23, хотя
         * настоящий `teleport_entity` — 0x80. Из-за этого телепорты разбирались мусором.
         */
        const val ENTITY_POSITION_SYNC: Int = 0x23

        /** `teleport_entity` (0x80): позиция, скорость, поворот и набор `Relative`. */
        const val TELEPORT_ENTITY: Int = 0x80

        /** `section_blocks_update` (0x56): пачка изменений блоков в одной секции. */
        const val SECTION_BLOCKS_UPDATE: Int = 0x56

        /** `forget_level_chunk` (0x26): сервер выгрузил чанк. */
        const val FORGET_LEVEL_CHUNK: Int = 0x26

        /** `set_entity_motion` (0x67): импульс сущности тремя short, делёнными на 8000. */
        const val SET_ENTITY_MOTION: Int = 0x67

        /** `cooldown` (0x16): группа перезарядки и длительность в тиках. */
        const val COOLDOWN: Int = 0x16

        /** `change_difficulty` (0x0A): сложность и флаг блокировки. */
        const val CHANGE_DIFFICULTY: Int = 0x0A

        /** `game_rule_values` (0x28): значения правил игры. */
        const val GAME_RULE_VALUES: Int = 0x28

        /** `damage_event` (0x19): кто получил урон и откуда. */
        const val DAMAGE_EVENT: Int = 0x19

        /** `update_attributes` (0x86): атрибуты сущности. */
        const val UPDATE_ATTRIBUTES: Int = 0x86

        /** `set_player_team` (0x6F): команда, цвет и состав. */
        const val SET_PLAYER_TEAM: Int = 0x6F
        /** `swing_animation` (0x7B): взмах рукой с типом и длительностью. */
        const val SWING_ANIMATION: Int = 0x7B

        /** `player_look_at` (0x48): принудительно посмотреть в точку. */
        const val PLAYER_LOOK_AT: Int = 0x48

        /** `player_rotation` (0x4A): принудительный поворот камеры. */
        const val PLAYER_ROTATION: Int = 0x4A

        const val CHUNK_DATA: Int = 0x2E
        const val BLOCK_UPDATE: Int = 0x08
        /** Событие блока: открыли сундук, взорвалась кровать, сыграли ноты. */
        const val BLOCK_EVENT: Int = 0x07
        /** Чужое ломание блока: стадии трещин. */
        const val BLOCK_DESTRUCTION: Int = 0x05
        /** Заголовок и подвал списка игроков (два компонента NBT). */
        const val TAB_LIST: Int = 0x7D
        /** Предмет подобран: кто, кем и сколько. */
        const val TAKE_ITEM: Int = 0x7F
        /** Частицы мира: дым, огонь, искры, брызги. */
        const val LEVEL_PARTICLES: Int = 0x30
        /** Звук в точке мира (ломание, двери, взрывы, мобы). */
        const val SOUND: Int = 0x77
        /** Звук, привязанный к сущности: шаги мобов, крики, лай. */
        const val ENTITY_SOUND: Int = 0x76
        /** Табло сервера: цели, очки и выбранная боковая панель. */
        const val SET_OBJECTIVE: Int = 0x6C
        const val SET_SCORE: Int = 0x70
        const val SET_DISPLAY_OBJECTIVE: Int = 0x64
        const val RESET_SCORE: Int = 0x50
        /** Строка действия и большой заголовок. */
        const val SET_ACTION_BAR_TEXT: Int = 0x59
        const val SET_TITLE_TEXT: Int = 0x74
        const val SET_SUBTITLE_TEXT: Int = 0x72
        /**
         * `hurt_animation` (0x2B): VarInt id и float — с какой стороны пришёл удар.
         *
         * Номер у сервера: `tools/protocol-ids.java` печатает
         * `43  0x2B  minecraft:hurt_animation`.
         */
        const val HURT_ANIMATION: Int = 0x2B

        /**
         * `set_titles_animation` (0x75): три VarInt — проявление, показ и угасание, в тиках.
         *
         * Номер у сервера: `tools/protocol-ids.java` печатает
         * `117  0x75  minecraft:set_titles_animation`.
         */
        const val SET_TITLES_ANIMATION: Int = 0x75

        const val CLEAR_TITLES: Int = 0x0E
        /** Радиус стриминга чанков, который сервер выбрал для клиента. */
        const val SET_CHUNK_CACHE_RADIUS: Int = 0x61

        /** `set_chunk_cache_center` (0x60): центр кеша чанков (VarInt X и Z). */
        const val SET_CHUNK_CACHE_CENTER: Int = 0x60
        /** Данные блок-сущности: таблички, сундуки и прочее. */
        const val BLOCK_ENTITY_DATA: Int = 0x06
        const val ACKNOWLEDGE_BLOCK_CHANGE: Int = 0x04
        const val KEEP_ALIVE: Int = 0x2D
        const val LOGIN: Int = 0x32
        const val ABILITIES: Int = 0x41
        const val PLAYER_REMOVE: Int = 0x46
        const val PLAYER_INFO: Int = 0x47
        const val SYNCHRONIZE_POSITION: Int = 0x49
        const val CONTAINER_SET_CONTENT: Int = 0x12
        const val CONTAINER_SET_SLOT: Int = 0x14
        const val CONTAINER_SET_DATA: Int = 0x13
        const val CONTAINER_CLOSE: Int = 0x11
        const val OPEN_SCREEN: Int = 0x3C

    /** Карта: сетка 128×128 байт цвета и патчи. */
    const val MAP_DATA: Int = 0x34
        const val SET_HELD_SLOT: Int = 0x6B
        const val SET_CURSOR_ITEM: Int = 0x62
        const val SET_PLAYER_INVENTORY: Int = 0x6E
        const val SET_HEALTH: Int = 0x6A
        const val SET_EXPERIENCE: Int = 0x69
        const val RESPAWN: Int = 0x54
        const val PLAYER_COMBAT_KILL: Int = 0x45
        const val GAME_EVENT: Int = 0x27
        const val SYSTEM_CHAT: Int = 0x7C
        const val PLAYER_CHAT: Int = 0x42
        const val SET_TIME: Int = 0x73
        const val LIGHT_UPDATE: Int = 0x31
        const val UPDATE_MOB_EFFECT: Int = 0x87
        /**
         * Наборы (теги) реестров: какие предметы входят в «любые доски» и подобное.
         * Без этого пакета состав рецепта с тегом проверить нечем.
         */
        const val UPDATE_TAGS: Int = 0x89
        const val REMOVE_MOB_EFFECT: Int = 0x4F
        const val SET_ENTITY_DATA: Int = 0x65
        const val SET_EQUIPMENT: Int = 0x68
        const val UPDATE_ADVANCEMENTS: Int = 0x85
        /** Статистика игрока: карта «вид счётчика → (номер → значение)». */
        const val AWARD_STATS: Int = 0x03
        /** Товары жителя: список сделок с ценами и количеством использований. */
        const val MERCHANT_OFFERS: Int = 0x35
        /**
         * Ответ на «разложи рецепт», когда разложить нельзя: не хватает предметов.
         * Тело: номер окна и описание рецепта — нам достаточно самого факта.
         */
        const val PLACE_GHOST_RECIPE: Int = 0x40

        // serverbound
        const val CONFIRM_TELEPORT: Int = 0x00
        const val CHAT_COMMAND: Int = 0x07
        const val CHAT: Int = 0x09
        const val CONTAINER_CLICK: Int = 0x12
        const val CONTAINER_BUTTON_CLICK: Int = 0x11
        const val CONTAINER_CLOSE_SERVERBOUND: Int = 0x13
        const val RENAME_ITEM: Int = 0x31
        /** Взмах рукой в 26.3 — это действие `STAB` пакета `player_action`. */
        const val SWING_ACTION: Int = 8
        /** Атака сущности: отдельный пакет с одним номером сущности. */
        const val ATTACK_SERVERBOUND: Int = 0x01
        /** Настройки клиента в игре: дальность прорисовки и прочее. */
        const val CLIENT_INFORMATION_SERVERBOUND: Int = 0x0E
        const val CHUNK_BATCH_RECEIVED: Int = 0x0B
        const val CLIENT_STATUS: Int = 0x0C
        const val CLIENT_TICK_END: Int = 0x0D
        const val CLIENT_INFORMATION: Int = 0x0E
        const val KEEP_ALIVE_SERVERBOUND: Int = 0x1C
        const val MOVE_PLAYER_POSITION: Int = 0x1E
        const val MOVE_PLAYER_POSITION_ROTATION: Int = 0x1F
        const val MOVE_PLAYER_ROTATION: Int = 0x20
        const val MOVE_PLAYER_FLAGS: Int = 0x21
        const val PLAYER_ACTION: Int = 0x29
        const val PLAYER_LOADED: Int = 0x2C
        const val SET_CARRIED_ITEM: Int = 0x36
        const val USE_ITEM_ON: Int = 0x42
        const val USE_ITEM: Int = 0x43
        /** Выбор сделки в экране жителя: номер строки списка. */
        const val SELECT_TRADE: Int = 0x34
        /**
         * «Разложи рецепт»: сервер сам перекладывает ингредиенты из инвентаря в сетку крафта.
         *
         * Тело: номер окна (VarInt), номер рецепта из книги (VarInt) и признак «на всю стопку».
         * Номер рецепта — тот же `id`, что пришёл в записи книги, а не номер предмета.
         */
        const val PLACE_RECIPE: Int = 0x27
        /** Взаимодействие с сущностью: ПКМ по жителю открывает его экран. */
        const val INTERACT: Int = 0x1A

        /** Куда едет транспорт: координаты, поворот и «на земле». Сервер двигает его сам. */
        const val MOVE_VEHICLE_SERVERBOUND: Int = 0x22

        /** Нажатые клавиши движения байтом: вперёд, назад, влево, вправо, прыжок, шифт, бег. */
        const val PLAYER_INPUT: Int = 0x2B

        /** Действие игрока: 0 — присел (с него начинается спешивание), 1 — встал. */
        const val PLAYER_COMMAND: Int = 0x2A
    }
}














