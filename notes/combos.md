# Комбо: раскладка и ввод

## Централизованная раскладка комбо (`ComboLayout`)

`abilities/ComboLayout.java` — единственный источник правды. `NarutoAddonMod.commonSetup` сначала
выкидывает из **базовой** `COMBO_MAP` записи базовых двойников (`narutomod:fireball`, `water_bullet`,
`substitution`, `chakra_charge`, `water_walk`) по пути, затем кладёт туда комбо из таблицы; так
перенос комбо не оставляет старую базовую копию на прежних клавишах. `NarutoAbilities.registerKeyCombos`
строит по той же таблице карту аддона для меню, `JutsuCommand` читает её же. Собственные
`defaultCombo()` в классах остались только запасным значением, таблица их перекрывает.

Правила раскладки: частое — короче; глаза и режимы на 3–4, потому что включаются и из меню; редкие
утилиты — на 4–5. Заняты **все** комбо длиной 1–3 (3 + 9 + 27; два двухклавишных слота, `13` и
`23`, занимают группы), в таблице 56 четырёхклавишных и 3 пятиклавишных комбо.
Троек всего три и они неизбежны, пока заняты все 3-клавишные: `111`, `222`, `333` — на безопасных
стойках. Все 4-клавишные с тройкой внутри оставлены пустыми; 5-клавишные имеют занятый 4-префикс.


### Короткие слоты (1–3 клавиши)
| Комбо | Техника |
| --- | --- |
| `1` | chakra_charge — Заряд чакры |
| `2` | chakra_fist — Кулак Чакры |
| `3` | water_walk — Хождение по воде |
| `11` | shadow_clone — Дзюцу Теневого Клона |
| `12` | substitution — Подмена |
| `21` | chakra_dash — Мгновенный рывок |
| `22` | rasengan — Расенган |
| `31` | chakra_feeding — Питание чакрой |
| `32` | kai — Кай |
| `33` | palm_block — Ладонный блок |
| `111` | silence — Подавление звука |
| `112` | fireball — Огненный шар |
| `113` | smoke_screen — Дымовая завеса |
| `121` | genjutsu — Гендзюцу |
| `122` | sharingan — Шаринган |
| `123` | chakra_shield — Чакра-щит |
| `131` | senjutsu_charging — Сендзюцу: Сбор Природной Энергии |
| `132` | chakra_sensing — Чувство чакры |
| `212` | henge — Хенге (Трансформация) |
| `213` | elemental_edge — Стихийная кромка |
| `221` | earth_wall — Стихия Земли — Стена Земли |
| `222` | chakra_regeneration — Регенерация чакрой |
| `223` | mind_transfer — Переселение разума |
| `231` | rasenshuriken — Стиль Ветра — Расенсюрикен |
| `232` | vacuum_blade — Вакуумный клинок |
| `233` | chibaku_tensei — Чибаку Тэнсэй — Планетарное Разрушение |
| `311` | wide_dig — Стиль Земли: Широкий прокоп |
| `312` | body_adaptation — Адаптация тела |
| `313` | byakugan — Бьякуган |
| `321` | rinnegan — Риннеган |
| `322` | dharma_eye — Глаз Дхармы |
| `323` | senrigan — Сенриган |
| `331` | tenseigan — Тенсейган |
| `332` | drunken_fist — Пьяный кулак |
| `333` | kamae — Камаэ |

### Длинные комбо (4–5 клавиш)
| Комбо | Техника |
| --- | --- |
| `1121` | multi_shadow_clone — Дзюцу Множественного Теневого Клона |
| `1122` | blade_rain — Дождь клинков |
| `1123` | chakra_marker — Бревно-Метка |
| `1131` | kamui_phasing — Камуи: Фазовое тело |
| `1132` | shadow_grab — Теневое подчинение |
| `1133` | clone_recall — Призыв: Возврат клонов |
| `1211` | chakra_workbench — Чакра-верстак (бывший `chakra_whetstone`, затем свободный слот) |
| `1212` | water_breath — Стиль Воды - Водяное Дыхание |
| `1213` | chibi_shadow_clone — Дзюцу Мини Теневого Клона |
| `1221` | wind_breath — Стиль Ветра - Ветряное Дыхание |
| `1231` | clone_swap — Техника обмена с клоном |
| `1232` | rinnegan_prison — Тюрьма Риннегана |
| `1233` | player_genjutsu — Гендзюцу: чужой разум |
| `1311` | water_clone — Техника водного клона |
| `1312` | mud_clone — Техника грязевого клона |
| `1313` | clay_clone — Техника глиняного клона |
| `1321` | face_swap — Гендзюцу: Подмена лица |
| `1322` | kirin — Стихия Молнии — Кирин |
| `1323` | fire_breath — Огненное Дыхание (без Шарингана); amaterasu — Аматэрасу (с открытым Шаринганом) |
| `2112` | storage_chest — Призыв: походный сундук |
| `2121` | chakra_cloak — Плащ чакры |
| `2122` | seal_vessel — Печать Восьми Триграмм |
| `2123` | iron_guardian — Призыв железного стража |
| `2131` | divided_cloak — Разделённый плащ |
| `2132` | seal_break — Разрыв печати |
| `2133` | perfect_cloak — Совершенный плащ |
| `2211` | clone_sparring — Техника спарринга с клоном |
| `2212` | explosion_silencer — Печать глушения взрывов |
| `2213` | katsuyu_network — Лечебная сеть Кацую |
| `2231` | lightning_mode — Стихия молнии: режим молнии |
| `2232` | kusa_giri — Срезание травы |
| `2233` | kesa_giri — Разрез кэса |
| `2312` | ore_sense — Стиль Земли: Чутьё руды |
| `2313` | gudodama_guard — Сфера Истины: защита |
| `2321` | orochimaru_body — Замена тела Орочимару |
| `2322` | kamui — Камуи (Шаринган) / mass_genjutsu — Массовое гендзюцу (Риннеган) / field_repair — Полевой ремонт (без глаза) / dimension_step — Врата, dimension_banish — Куб, dimension_expel — Выдворение (Глаз Дхармы) |
| `2323` | eight_gates — Восемь Внутренних Врат |
| `2331` | bleeding_blade — Кровоточащий клинок |
| `2332` | sage_mode — Режим Мудреца |
| `3123` | shuriken_shadow — Техника теневого сюрикена |
| `3131` | size_expansion — Частичное увеличение |
| `3132` | clone_decoy — Техника клона-приманки |
| `3133` | clone_medic — Техника медицинского клона |
| `3212` | projectile_cut — Рассечение снарядов |
| `3213` | tailed_ball — Шар хвостатого зверя |
| `3221` | yin_yang_heal — Высвобождение Инь-Ян: Восстановление |
| `3223` | curse_seal_one — Проклятая печать |
| `3231` | tailed_cloak — Плащ хвостатого зверя |
| `3232` | camellia_dance — Танец камелии |
| `3233` | bone_bullets — Костяные пули |
| `3311` | bone_tools — Костяной мультитул |
| `3312` | six_paths_mode — Режим Шести Путей |
| `3313` | earth_breath — Стиль Дерева - Дыхание Земли (только по свитку) |
| `3323` | campfire — Стиль Огня - Техника костра |
| `21231` | suiton_watering — Стихия Воды: Орошение |

## Группы: тап / Shift / удержание

Группа — одно базовое комбо и до трёх техник за ним. Таких записей нет в `ComboLayout`: базовое
комбо регистрируется в `COMBO_MAP` под carrier-ом `byakugan_farsight`, а вариант выбирает
`ComboGroup.resolve`. Требование (`require`) должно быть активно, иначе строка не появляется в меню
и сервер отказывает в касте. Пустая ячейка — слот сознательно не занят.

| Комбо | Требование | Тап | Shift | Удержание |
| --- | --- | --- | --- | --- |
| `122` | eight_gates | gate_peacock — Восемь врат: Утренний павлин | — | — |
| `313` | eight_gates | gate_tiger — Восемь врат: Дневной тигр | — | — |
| `321` | eight_gates | gate_elephant — Восемь врат: Вечерний слон | — | — |
| `13` | — | water_bullet — Водяная пуля | — | beast_carry — Переноска зверя |
| `23` | — | chakra_adhesion — Сцепление чакрой | — | — (чакра-нить на отдельной клавише `R`, удержание) |
| `133` | — | flame_wave — Огненная волна | — | flame_fist — Огненный кулак (toggle) |
| `211` | — | water_wave — Водяная волна | — | water_hand — Водяная рука (toggle) |
| `2311` | — | ore_excavation — Стиль Земли: Рудокоп | — | ore_vein_mining — Стиль Земли: Живая кирка |
| `3112` | byakugan | juken_stance — Стойка Мягкого кулака | juken_purge — Мягкий кулак: Сброс | sixty_four_palms — Шестьдесят четыре ладони |
| `3112` | dharma_eye | armor_collapse — Дхарма: Коллапс брони | — | space_drill — Дхарма: Бур пространства |
| `3112` | tenseigan | flesh_rupture — Тенсейган: Разрыв плоти | — | zero_gravity — Тенсейган: Нулевая гравитация |
| `3112` | sharingan | kurai — Курай | suggestion — Внушение | chakra_trail — След чакры |
| `3112` | rinnegan | black_rod — Чёрный стержень | naraka_path — Путь Нарака: Двор Царя Ада | outer_chains — Внешний Путь: Цепи Чакры |
| `3112` | senrigan | senrigan_pulse — Сенриган: Пульс | senrigan_deathmark — Сенриган: Метка Судьбы | senrigan_deathstep — Сенриган: Шаг Судьбы |
| `3113` | byakugan | rotation — Небесное вращение | circular_block — Круговая защита | rotation — Небесное вращение |
| `3113` | dharma_eye | black_rod_throw — Дхарма: Чёрный стержень | — | — |
| `3113` | six_paths_mode | gudodama_launch — Сфера Истины: бросок | gudodama_form — Сфера Истины: форма | gudodama_launch — Сфера Истины: бросок |
| `3113` | tenseigan | orb_shot — Тенсейган: Выстрел сферой | orb_cocoon — Тенсейган: Кокон сфер | orb_shot — Тенсейган: Выстрел сферой |
| `3113` | sharingan | kotoamatsukami — Котоамацуками | kagutsuchi — Кагуцути | — |
| `3113` | rinnegan | asura_missiles — Путь Асуры: Самонаводящиеся снаряды | — | universal_force — Вселенская Сила |
| `3113` | senrigan | senrigan_sight — Взор Сенригана | senrigan_freecam — Сенриган: Взгляд Странника | — |
| `3121` | byakugan | air_palm — Пустая ладонь | eight_trigrams_collapse — Обрушение горы | chakra_grip — Хватка чакры |
| `3121` | dharma_eye | sewing_pocket — Дхарма: Шовный карман | — | sewing_lock — Дхарма: Шовный замок |
| `3121` | tenseigan | projectile_reflect — Тенсейган: Отражение | gravity_press — Тенсейган: Пресс | telekinesis_loot — Тенсейган: Телекинез |
| `3121` | sharingan | illusory_double — Иллюзорный двойник | izanagi — Идзанаги | — |
| `3121` | rinnegan | outer_armor — Внешний Путь: Оболочка Чакры | item_attraction — Сила притяжения | momoshiki_absorption — Поглощение Момошики |
| `3121` | senrigan | senrigan_evasion — Уклонение Сенригана | senrigan_world — Сенриган: Власть над Миром | — |
| `3211` | — | mokuton_growth — Стихия Дерева: Рост | — | wood_breath — Стиль Дерева - Дыхание Роста |
| `3321` | byakugan | palm_lance — Копьё ладони | byakugan_sonar — Бьякуган: Сонар | — |
| `3321` | dharma_eye | size_shift — Дхарма: Размер | cube_summon — Дхарма: Куб | size_shift — Дхарма: Размер |
| `3321` | tenseigan | otsutsuki_will — Тенсейган: Воля Оцуцуки | — | golden_wheel — Тенсейган: Золотое колесо |
| `3122` | tenseigan | gravity_well — Тенсейган: Гравитационный колодец | — | gravity_drill — Тенсейган: Гравитационный бур |
| `3321` | sharingan | susanoo — Сусано | — | — |
| `3321` | rinnegan | limbo — Лимб: Пограничная тюрьма | — | chakra_transfer — Печать передачи |
| `3321` | senrigan | senrigan_flight — Полёт Сенригана | senrigan_guidance — Наводка Сенригана | — |

Для `133` и `211` удержание — **жест включения/выключения `TOGGLE`**, а не канал: после
срабатывания клавишу можно отпустить, повторное удержание выключает стойку. `Shift` не используется.
Волны не добавляют узлов: `flame_wave` открывается узлом `ability:flame_fist`, `water_wave` —
узлом `ability:water_hand`; освоение волны и стойки хранится отдельно.

### Единая сетка комбо (актуально)

Все шесть веток-глаз используют одни и те же рабочие комбо: **`3112` / `3113` / `3121` / `3321`**, каждое — тап / шифт / удержание. Одно и то же сочетание у разных глаз значит технику своего слота; какую именно — решает `ComboGroup.resolve(..., INinjaData)` по активному глазу или режиму. Комбо открытия глаз: Шаринган `122`, Риннеган `321`, Бьякуган `313` (группы `ComboGroup` без требования; при открытых Вратах те же комбо отдают техники Врат через `require(..., "eight_gates")`), Дхарма `322`, Тенсейган `331`, Сенриган `323` — по `ComboLayout`.

| слот | Бьякуган | Тенсейган | Шаринган | Риннеган | Дхарма | Сенриган |
| --- | --- | --- | --- | --- | --- | --- |
| `3112` тап | juken_stance | flesh_rupture | kurai | black_rod | armor_collapse | senrigan_pulse |
| `3112` шифт | juken_purge | — | suggestion | naraka_path | — | senrigan_deathmark |
| `3112` удержание | sixty_four_palms | zero_gravity | chakra_trail | outer_chains | space_drill | senrigan_deathstep |
| `3113` тап | rotation | orb_shot | kotoamatsukami | asura_missiles | black_rod_throw | senrigan_sight |
| `3113` шифт | circular_block | orb_cocoon | kagutsuchi | — | — | senrigan_freecam |
| `3113` удержание | rotation | orb_shot | — | universal_force | — | — |
| `3121` тап | air_palm | projectile_reflect | illusory_double | outer_armor | sewing_pocket | senrigan_evasion |
| `3121` шифт | eight_trigrams_collapse | gravity_press | izanagi | item_attraction | — | senrigan_world |
| `3121` удержание | chakra_grip | telekinesis_loot | — | momoshiki_absorption | sewing_lock | — |
| `3321` тап | palm_lance | otsutsuki_will | susanoo | limbo | size_shift | senrigan_flight |
| `3321` шифт | byakugan_sonar | gravity_well | — | — | cube_summon | senrigan_guidance |
| `3321` удержание | — | golden_wheel | — | chakra_transfer | size_shift | — |

Слот `3113` делится Тенсейганом и режимом 6 путей: `gudodama_launch` / `gudodama_form` идут первыми в списке групп и выигрывают, пока режим 6 путей активен. Режим может дожить до смены глаза, поэтому на время его работы слот `3113` принадлежит шарам 6 путей, а не текущему глазу. `gudodama_guard` слот больше не занимает: у щита своё комбо `2313` и `ComboGroup.require("gudodama_guard", "six_paths_mode")`, поэтому в меню он появляется только при открытом режиме.

**Бросок сфер — канал с залпом** (21.11.2026). Раньше `gudodama_launch` был INSTANT: тап и удержание делали одно и то же, а удержание слота `3113` уходило щиту. Теперь бросок — CHANNELED по образцу тенсейгановского `orb_shot`: тап (`MIN_ACTIVATE` → `handleCost(-1)` + `performServer(-1)`) бросает одну сферу; удержание каждые `ORB_INTERVAL = 10` тиков тянет из запаса ещё одну (каждая — 40 чакры и одна сфера запаса) и на отпускании бросает все разом узким веером (`2°` между сферами, `ChakraOrbEntity.launch(..., Vec3 direction)`). Каждая сфера бьёт на полную, поэтому залп из N наносит в N раз больше. Когда запас кончился, канал просто перестаёт расти, а игрок сам решает, когда отпустить. КД 1 с регистрируется в `performServer`, а не в activate-пакете (каналы туда не ходят). Освоение — `recordMasteryCredit` по тикам, `recordMastery` пустой.

Гравитационный крюк удалён как отдельная техника. Если изучен Тенсейган (`ability:tenseigan`), Чакра-нить сама тянет дальше (48 блоков вместо 32) и быстрее (×1.4).
Требование к глазу/режиму задаётся на каждую технику через `ComboGroup.require("technique", "toggle")`; то же самое проверяется на сервере в `ComboRequirement` (activate-пакет — кроме выключения уже идущей стойки; channel-пакет — только `START`). Без открытого глаза/режима комбо молчит.

Исключения — техники на собственных комбо, тоже требующие глаз: `gravity_drill` (`3122`, Тенсейган), `chibaku_tensei` (`233`, Риннеган), `rinnegan_prison` (`1232`, Риннеган).
### Механизм ввода: ComboGroup / ComboModifierMixin / carrier

У каждой группы три модификатора (`ComboGroup.Modifier`: `CLICK`/`SHIFT`/`HOLD`). Базовый мод
(`com.sekwah.narutomod.abilities.NarutoAbilities`) знает только «комбо → одна техника», поэтому каждая
группа регистрируется в его `COMBO_MAP` под общим **carrier**-ом `narutoaddon:byakugan_farsight`
(канальная техника — чтобы базовый обработчик ждал удержание и сообщал об отпускании). Настоящий выбор
варианта делает `mixin/client/ComboModifierMixin`, перехватывая `NarutoAbilities#triggerAbility(long)` и
`#handleCharging(long, ChannelStatus)`: по базовому комбо и модификатору нажатия он резолвит технику
через `ComboGroup#resolve(long, Modifier)`. Группы регистрируются в `NarutoAddonMod#commonSetup`,
меню техник (`client/gui/JutsuScreen`) показывает одну строку на группу, а shift/hold-варианты
описывает в её тултипе; carrier в списке пропускается.
`dharma_eye` — базовый глаз ветки Дхармы; стоит отдельным комбо `322` (вне четырёх групп) и кастуется
как обычный тоггл: из меню техник или с клавиш.

На одно базовое комбо теперь можно повесить несколько групп: `ComboGroup.require("technique", "toggle")`
помечает технику доступной только при активном глазе/режиме; `resolve(..., INinjaData)` перебирает
группы в порядке регистрации, первая подходящая — приоритет; сервер повторяет проверку в
`ComboRequirement` (activate-пакет с исключением для выключения стойки, channel-пакет только для START);
меню техник пока показывает все группы, UI — отдельной задачей.


На одно базовое комбо можно повесить несколько групп: `BY_COMBO` хранит `List<Group>`, `ComboGroup.require("technique", "toggle")` помечает технику доступной только при активном глазе/режиме, а `resolve(..., INinjaData)` перебирает группы в порядке регистрации — первая подходящая и задаёт приоритет. Сервер повторяет проверку в `ComboRequirement` (activate-пакет с исключением для выключения стойки, channel-пакет только для `START`). Меню техник (`JutsuScreen#buildEntries`) показывает только технику работающего глаза: `requirementActive` скрывает и группы, и собственные комбо с `require` (kamui, kamui_phasing, amenominaka, animal_path, rinbo_hengoku, six_paths_mode добавлены в таблицу), а `tick()` пересобирает список при смене набора открытых глаз/режимов.
`ComboGroup#resolveForCast` (клиент, `mixin/client/ComboModifierMixin`) — отдельный порядок **для ответа игроку**: рука работающего глаза/режима побеждает даже невыученной (сервер назовёт, что разблокировать — `jutsu.fail.notunlocked`), пустой слот работающего глаза даёт `jutsu.fail.combo.noarm` вместо тишины, а без открытого глаза берётся выученная рука (сервер скажет, какой глаз нужен), затем любая. Исключение — явная пара `fallback(...)` в `ComboGroup`: Аматэрасу на `1323` при открытом Шарингане, если она ещё не изучена, отдаёт базовое Огненное дыхание (изученное и без требования). `STOP` канала всегда шлётся по запомненной на `START` руке (`narutoaddon$holdArm`) — иначе закрытый в удержании глаз оставлял канал висеть навсегда.
Меню J: у группы строка на каждую **изученную** руку с пометкой `Shift`/`Hold`; если техника в группе повторяется в двух слотах (`rotation`/`rotation`, `size_shift`/`size_shift`, `orb_shot`/`orb_shot`) — одна строка. Пустые слоты: Byakugan `3321` (hold), Dharma `3112` (shift), `3113` (hold), Tenseigan `3112` (shift), Sharingan `3113` (hold) и `3321` (shift/hold), Rinnegan `3113`/`3321` (shift), Senrigan `3113`/`3121`/`3321` (hold). Комбо `23` теперь одиночное (`chakra_adhesion`), потому что у чакра-нити своя клавиша. У каждой руки групп есть узел в дереве; у волн `water_wave`/`flame_wave` это тот же узел, что и у соответствующей стойки.
