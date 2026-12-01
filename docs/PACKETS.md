# Пакеты play 26.3: что разобрано

Таблица собрана из самого сервера (`tools/mcd/ids.txt`, вывод `tools/protocol-ids.java`),
а не из вики: номера — это порядок регистрации пакетов в 26.3. Состояние на 30.11.2026.

Статусы: ✅ разобран и влияет на игру; 🟡 разобран частично; ⬜ не разобран.
«Пункт» — номер пункта в [PLAN-100.md](PLAN-100.md), который это закрывает.

| id | пакет | статус | пункт | что не так / что нужно |
|---|---|---|---|---|
| 0x00 | `bundle_delimiter` | ✅ | — | пачки пакетов считаются (1-22) |
| 0x01 | `add_entity` | ✅ | — | разобран |
| 0x02 | `animate` | ✅ | — | взмах и критический удар; пробуждение без анимации |
| 0x03 | `award_stats` | ✅ | — | разобран |
| 0x04 | `block_changed_ack` | ✅ | — | номер подтверждения сохраняется |
| 0x05 | `block_destruction` | ✅ | — | разобран |
| 0x06 | `block_entity_data` | 🟡 | 3-02 | таблички и поршни; остальные блок-сущности не рисуются |
| 0x07 | `block_event` | 🟡 | 3-02 | только сундук; ноты, шалкер, кровать, колокол — нет |
| 0x08 | `block_update` | ✅ | — | разобран |
| 0x09 | `boss_event` | ✅ | — | разобран |
| 0x0A | `change_difficulty` | ✅ | — | сложность и блокировка |
| 0x0B | `chunk_batch_finished` | 🟡 | 1-16 | счётчик есть, прогресс загрузки не показывается |
| 0x0C | `chunk_batch_start` | ✅ | — | пачки считаются |
| 0x0D | `chunks_biomes` | ✅ | — | биомы чанка применяются, меш пересобирается (1-16b) |
| 0x0E | `clear_titles` | ✅ | — | разобран |
| 0x0F | `command_suggestions` | ✅ | — | ответ сервера с диапазоном замены (1-08a) |
| 0x10 | `commands` | ⬜ | 1-08 | дерево команд Brigadier |
| 0x11 | `container_close` | ✅ | — | разобран |
| 0x12 | `container_set_content` | ✅ | — | разобран |
| 0x13 | `container_set_data` | ✅ | — | разобран |
| 0x14 | `container_set_slot` | ✅ | — | разобран |
| 0x15 | `cookie_request` | ✅ | — | ответ пустой cookie |
| 0x16 | `cooldown` | ✅ | — | затемнение слота хотбара |
| 0x17 | `custom_chat_completions` | ✅ | — | наборы дополнений (1-08b) |
| 0x18 | `custom_payload` | ✅ | — | бренд сервера; свой бренд отправляется |
| 0x19 | `damage_event` | ✅ | — | наклон модели по источнику |
| 0x1A | `debug/block_value` | ✅ | — | осознанно игнорируется (1-23) |
| 0x1B | `debug/chunk_value` | ✅ | — | осознанно игнорируется (1-23) |
| 0x1C | `debug/entity_value` | ✅ | — | осознанно игнорируется (1-23) |
| 0x1D | `debug/event` | ✅ | — | осознанно игнорируется (1-23) |
| 0x1E | `debug_sample` | ✅ | — | осознанно игнорируется (1-23) |
| 0x1F | `delete_chat` | ✅ | — | строка удаляется по номеру или полной подписи (1-18b) |
| 0x20 | `disconnect` | ✅ | — | разобран |
| 0x21 | `disguised_chat` | ✅ | — | имя из типа чата и текст (1-18a) |
| 0x22 | `entity_event` | ✅ | — | разобран |
| 0x23 | `entity_position_sync` | ✅ | — | разобран; живой лог «Синхронизация позиции» |
| 0x24 | `explode` | ✅ | — | разобран |
| 0x25 | `add_transient_block` | ✅ | — | блок ставится и чанк пересобирается |
| 0x26 | `forget_level_chunk` | ✅ | — | чанк и меш забываются; живой лог «Забыт чанк сервером» |
| 0x27 | `game_event` | ✅ | — | разобран |
| 0x28 | `game_rule_values` | ✅ | — | карта правил в F3 |
| 0x29 | `game_test_highlight_pos` | ✅ | — | осознанно игнорируется (1-23) |
| 0x2A | `mount_screen_open` | ✅ | — | окно, колонки, сущность (1-12) |
| 0x2B | `hurt_animation` | ✅ | — | разобран |
| 0x2C | `initialize_border` | ✅ | — | разобран и применён |
| 0x2D | `keep_alive` | ✅ | — | разобран |
| 0x2E | `level_chunk_with_light` | ✅ | — | разобран |
| 0x2F | `level_event` | ✅ | — | разобран |
| 0x30 | `level_particles` | ✅ | — | разобран |
| 0x31 | `light_update` | ✅ | — | обновление света секций |
| 0x32 | `login` | ✅ | — | разобран |
| 0x33 | `low_disk_space_warning` | ✅ | — | предупреждение в лог |
| 0x34 | `map_item_data` | ✅ | — | разобран |
| 0x35 | `merchant_offers` | ✅ | — | разобран |
| 0x36 | `move_entity_pos` | ✅ | — | разобран |
| 0x37 | `move_entity_pos_rot` | ✅ | — | разобран |
| 0x38 | `move_minecart_along_track` | ⬜ | 1-14 | движение вагонетки по рельсам |
| 0x39 | `move_entity_rot` | ✅ | — | разобран |
| 0x3A | `move_vehicle` | ✅ | — | позиция и углы транспорта (1-14a) |
| 0x3B | `open_book` | ✅ | — | открывает книгу из руки (1-13a) |
| 0x3C | `open_screen` | ✅ | — | разобран |
| 0x3D | `open_sign_editor` | ✅ | — | позиция и сторона (1-13b) |
| 0x3E | `ping` | ✅ | — | ответ `pong` с тем же номером |
| 0x3F | `pong_response` | ✅ | — | ответ на `ping_request`; задержка в F3 и Tab (1-29) |
| 0x40 | `place_ghost_recipe` | ✅ | — | разобран |
| 0x41 | `player_abilities` | ✅ | — | разобран |
| 0x42 | `player_chat` | ✅ | — | разобран |
| 0x43 | `player_combat_end` | ✅ | — | длительность сохраняется |
| 0x44 | `player_combat_enter` | ✅ | — | разбирается (полей нет) |
| 0x45 | `player_combat_kill` | ✅ | — | сообщение о смерти в чат и на экран |
| 0x46 | `player_info_remove` | ✅ | — | разобран |
| 0x47 | `player_info_update` | 🟡 | 1-18 | пинг, порядок и отображаемое имя используются; режим игрока в Tab не рисуется |
| 0x48 | `player_look_at` | ✅ | — | разобран тестом и командой; вживую сервер прислал `player_position` |
| 0x49 | `player_position` | ✅ | — | разобран |
| 0x4A | `player_rotation` | ✅ | — | живой лог «Поворот камеры: 90,0» |
| 0x4B | `recipe_book_add` | ✅ | — | разобран |
| 0x4C | `recipe_book_remove` | ✅ | — | разобран и применён |
| 0x4D | `recipe_book_settings` | ✅ | — | разобран и применён |
| 0x4E | `remove_entities` | ✅ | — | разобран |
| 0x4F | `remove_mob_effect` | ✅ | — | разобран |
| 0x50 | `reset_score` | ✅ | — | разобран |
| 0x51 | `resource_pack_pop` | ✅ | — | снятие одного или всех (1-10a) |
| 0x52 | `resource_pack_push` | ✅ | — | URL, хеш, обязательность, отказ (1-10a) |
| 0x53 | `post_effects` | ✅ | — | шейдерный пост-эффект, игнор (1-24) |
| 0x54 | `respawn` | ✅ | — | разобран |
| 0x55 | `rotate_head` | ✅ | — | разобран |
| 0x56 | `section_blocks_update` | ✅ | — | живой `fill`: 91 и 30 блоков применены |
| 0x57 | `select_advancements_tab` | ✅ | — | вкладка сохраняется |
| 0x58 | `server_data` | ✅ | — | MOTD и размер иконки |
| 0x59 | `set_action_bar_text` | ✅ | — | разобран |
| 0x5A | `set_border_center` | ✅ | — | разобран и применён |
| 0x5B | `set_border_lerp_size` | ✅ | — | разобран и применён |
| 0x5C | `set_border_size` | ✅ | — | разобран и применён |
| 0x5D | `set_border_warning_delay` | ✅ | — | разобран и применён |
| 0x5E | `set_border_warning_distance` | ✅ | — | разобран и применён |
| 0x5F | `set_camera` | ✅ | — | камера у наблюдаемой сущности (1-20a) |
| 0x60 | `set_chunk_cache_center` | ✅ | — | центр кеша чанков, X и Z (0-01) |
| 0x61 | `set_chunk_cache_radius` | ✅ | — | разобран |
| 0x62 | `set_cursor_item` | ✅ | — | разобран |
| 0x63 | `set_default_spawn_position` | ✅ | — | точка и углы в F3 (1-20b) |
| 0x64 | `set_display_objective` | ✅ | — | разобран |
| 0x65 | `set_entity_data` | ✅ | — | разобран |
| 0x66 | `set_entity_link` | ✅ | — | разобран |
| 0x67 | `set_entity_motion` | ✅ | — | живой лог «Импульс»; предсказание на 2 тика |
| 0x68 | `set_equipment` | ✅ | — | разобран |
| 0x69 | `set_experience` | ✅ | — | разобран |
| 0x6A | `set_health` | ✅ | — | разобран |
| 0x6B | `set_held_slot` | ✅ | — | разобран |
| 0x6C | `set_objective` | ✅ | — | разобран |
| 0x6D | `set_passengers` | ✅ | — | разобран |
| 0x6E | `set_player_inventory` | ✅ | — | разобран |
| 0x6F | `set_player_team` | ✅ | — | цвет команды в Tab (префикс — долг) |
| 0x70 | `set_score` | ✅ | — | разобран |
| 0x71 | `set_simulation_distance` | ✅ | — | радиус в F3 (1-20b) |
| 0x72 | `set_subtitle_text` | ✅ | — | разобран |
| 0x73 | `set_time` | ✅ | — | разобран |
| 0x74 | `set_title_text` | ✅ | — | разобран |
| 0x75 | `set_titles_animation` | ✅ | — | разобран |
| 0x76 | `sound_entity` | ✅ | — | разобран |
| 0x77 | `sound` | ✅ | — | разобран |
| 0x78 | `start_configuration` | ✅ | — | клиент помечает возврат в конфигурацию (1-21c) |
| 0x79 | `stop_sound` | ✅ | — | все звуки останавливаются |
| 0x7A | `store_cookie` | ✅ | — | cookie сохраняется |
| 0x7B | `swing_animation` | ✅ | — | разобран тестом; вживую пакет не наблюдался |
| 0x7C | `system_chat` | ✅ | — | разобран |
| 0x7D | `tab_list` | ✅ | — | разобран |
| 0x7E | `tag_query` | ✅ | — | номер и NBT сохраняются |
| 0x7F | `take_item_entity` | ✅ | — | разобран |
| 0x80 | `teleport_entity` | ✅ | — | разобран тестом; вживую сервер шлёт 0x23 |
| 0x81 | `test_instance_block_status` | ✅ | — | осознанно игнорируется (1-23) |
| 0x82 | `ticking_state` | ✅ | — | осознанно игнорируется (1-23) |
| 0x83 | `ticking_step` | ✅ | — | осознанно игнорируется (1-23) |
| 0x84 | `transfer` | ✅ | — | адрес и порт перевода (1-11a) |
| 0x85 | `update_advancements` | ✅ | — | разобран |
| 0x86 | `update_attributes` | ✅ | — | скорость движения (здоровье/атака — долг) |
| 0x87 | `update_mob_effect` | ✅ | — | разобран |
| 0x88 | `update_recipes` | ⬜ | 1-19c | обновление рецептов |
| 0x89 | `update_tags` | ✅ | — | разобран |
| 0x8A | `projectile_power` | ✅ | — | сила сохраняется по номеру снаряда (1-20b) |
| 0x8B | `custom_report_details` | ✅ | — | экран ссылок и отчёта (1-15b) |
| 0x8C | `server_links` | ✅ | — | экран ссылок из меню паузы (1-15b) |
| 0x8D | `waypoint` | ✅ | — | полоса локаторов на HUD (1-06) |
| 0x8E | `clear_dialog` | ⬜ | 1-07 | закрыть диалог |
| 0x8F | `show_dialog` | ⬜ | 1-07 | показать диалог |

Итого: 144 пакета — ✅ 136, 🟡 4, ⬜ 4.



















