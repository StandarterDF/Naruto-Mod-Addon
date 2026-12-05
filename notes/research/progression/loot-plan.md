# План распределения свитков по мирам и контейнерам

Статус: **историческая схема, не реализация**. JSON не изменялись. Chance/weights — стартовые предложения.
Актуальные источники четырёх поздних свитков сведены в §9; все старые строки о источниках и гейтах ниже
не следует читать как описание текущего кода.

## 1. Правила

1. Поздний свиток не выпадает в раннем Overworld или рыбалке.
2. Награды боссов выдаются **флагом, а не свитком**: победил — можешь прокачать в меню.
   Майлстоун в `claimedBossMilestones` открывает покупку узла (`canPurchaseUnlock`) и активацию;
   никакого предмета не выдаётся — нечего сжечь, потерять или продать. Очки скиллов тратятся как обычно.
3. Случайные пулы содержат только техники своего этапа.
4. Дубликат свитка не раскрывает позднюю технику из другого мира.
5. Если поздний свиток найден в доступном до босса мире, при чтении проверяется майлстоун.
6. Флаг не равно купленный узел: майлстоун лишь разрешает покупку; узел покупается за очки
   в меню при выполненных tier/базах. Чтение позднего свитка также запрещено до майлстоуна; свиток не тратится.
7. Поздний предметный дроп дополнительно проверяет мировые предпосылки, а не только майлстоун игрока.

## 2. Фиксированные награды боссов (флаги, не свитки)

| Босс | Майлстоун | Флаг открывает в меню | Что открывает |
|---|---|---|---|
| Древний страж | `elder_guardian` | покупка Камуи + eligibility Плаща чакры | Камуи + Плащ чакры |
| Визер | `wither` | покупка Хвостатого плаща | 6 Врат + Хвостатый плащ |
| Эндер-дракон | `ender_dragon` | покупка Риннегана и Расенсюрикена | 7 Врат + Риннеган |
| Эндер-дракон | `six_paths_dragon` | только флаг | Первая половина цепочки Шести Путей |
| Варден | `warden` | покупка Мудреца и Совершенного плаща | 8 Врат + Мудрец + Совершенный плащ |
| Варден | `warden_six_paths` | флаг участия; при обоих флагах — покупка Шести Путей | Шесть Путей |

Условие для всех — участие ≥15% фактического урона. Повторное убийство ничего не меняет:
флаг уже стоит. Очки за узел тратятся как обычно; без флага узел заблокирован с причиной.
Базовый `scroll_eight_gates` больше не является наградой Визера: он находится заранее в Overworld.

### 2.1. Мечи Тумана из Вардена

Сейчас `GreatSwordDrops` даёт `10%` шанс выпасть одному из семи мечей Тумана при любой смерти
Вардена. Владелец требует персональный гейт: **сам игрок должен нанести ≥33% HP Визера**,
иначе меч не выпадает. «Кто-то победил Визера» недостаточно.

Предлагается персональный майлстоун `wither_sword_unlock` (заменяет старый мировой
`witherDefeated`):

- выдаётся при смерти `WitherBoss` только участникам с долей ≥33% фактического урона
  (клоны и снаряды атрибутируются владельцу, как в общем правиле участия);
- хранится в NBT игрока (`claimedBossMilestones`), а не в `SavedData` мира;
- `GreatSwordDrops` проверяет майлстоун убийцы **до** броска `10%`;
- если майлстоуна нет, меч не выпадает вообще;
- после получения майлстоуна работает прежний шанс `10%` и выбор одного меча из семи.

Семь мечей: `samehada`, `kubikiribocho`, `nuibari`, `kiba`, `kabutowari`, `hiramekarei`, `shibuki`.
Гейт относится только к дропу с Вардена. Крафт, торговля, creative и уже существующие предметы
не меняются.

Персональный майлстоун выбран вместо мирового флага, чтобы меч надо было заслужить самому:
общий порог участия по боссам ≥15%, но для мечей нужен именно Визер на ≥33%. Для старых миров
без майлстоуна нужен debug-команда оператора `/naruto debug boss wither_sword_unlock <игрок>`;
автоматически угадывать, бил ли Визера до обновления, нельзя.
Книга-путеводитель (§5.1 в `balance-change-plan.md`) объясняет правило понятным текстом,
а записка в мире даёт лишь туманный намёк.

## 3. Случайные пулы по этапам

### 3.1 Ранний Overworld — Tier1

Источники: simple dungeon, mineshaft, desert pyramid, jungle temple, igloo, ruined portal,
underwater ruins, shipwreck supply/map, pillager outpost.

Предлагаемый пул:

| item | weight | Примечание |
|---|---:|---|
| `scroll_rasengan` | 1 | Базовая техника |
| `scroll_multi_shadow_clone` | 2 | После теневого клона |
| `scroll_curse_seal_two` | 2 | Новое; должно появляться раньше плаща |
| `scroll_sharingan` | 1 | Ранний глаз |
| `scroll_byakugan` | 1 | Ранний глаз |
| `scroll_workbench` | 1 | Утилита структур |

Chance 0.10, luck 0.05, 1 предмет. Стат-свитки остаются в `goods`/`dungeons`/археологии.

### 3.2 Продвинутый Overworld — Tier2

Источники: stronghold, village weaponsmith, shipwreck treasure, а также структуры аддона
(samurai dojo, sacred tree, ANBU camp) через отдельные небольшие пулы. Nether bridge и bastion
исключены: это отдельный предбоссовый пул Nether.

| item | weight | Примечание |
|---|---:|---|
| `scroll_eight_gates` | 3 | Врата 1–5 без боссов |
| `scroll_senrigan` | 2 | Утилитарный глаз |
| `scroll_senrigan_*` | 2 | Техники того же этапа |
| `scroll_curse_seal_two` | 2 | Повторный шанс |
| `scroll_rasengan` | 4 | Повторный шанс |
| `scroll_sharingan` | 2 | Повторный шанс |
| `scroll_byakugan` | 2 | Повторный шанс |
| `scroll_multi_shadow_clone` | 3 | Повторный шанс |

Chance 0.18, luck 0.06. Убрать `scroll_sage_mode` и `scroll_kotoamatsukami`.

### 3.3 Ocean Monument

Фиксированно: Камуи + eligibility плаща.

Случайный пул Древнего стража:

| item | weight |
|---|---:|
| `scroll_kamui_phasing` | 2 |
| `scroll_gate_peacock` | 1 |
| `technique_scroll` | 3 |

Удалить `scroll_seal_vessel`, `scroll_perfect_cloak`, `scroll_tailed_cloak`: они относятся к End/Deep Dark.

### 3.4 Nether / Визер

Фиксированно: Хвостатый плащ + 6 Врат.

Случайный пул Визера:

| item | weight |
|---|---:|
| `scroll_gate_tiger` | 1 |
| `scroll_gate_elephant` | 1 |
| `scroll_susanoo` | 2 |
| `scroll_tsukuyomi` | 2 |
| `scroll_amaterasu` | 2 |
| `toneri_scarf` | 1 |

Удалить `scroll_sage_mode` и `scroll_tailed_ball`. Шар хвостатого зверя требует Совершенного плаща,
поэтому появляется только в Deep Dark.

### 3.5 End / End City

Фиксированно драконом: Расенсюрикен, Риннеган, 7 Врат.

Случайный пул End City:

| Семейство | weight | Примечание |
|---|---:|---|
| `scroll_chibaku_tensei` | 3 | Требует Риннеган |
| `scroll_seal_vessel` | 2 | Создаёт сосуд |
| `scroll_divided_cloak` | 2 | Поддержка, требует сосуд |
| `scroll_tenseigan` | 1 | Чтение требует `ender_dragon` |
| `scroll_*` Тенсейгана | 2 | То же требование |
| `scroll_amaterasu`/`kagutsuchi`/`susanoo`/`tsukuyomi` | 2 | Мангэкё |
| `scroll_izanagi`/`izanami` | 1 | Поздние искусства |
| `scroll_kotoamatsukami` | 2 | Позднее искусство |
| `scroll_kirin` | 2 | Требует Режим молнии |

Chance 0.6, luck 0.10. Удалить Риннеган, Расенсюрикен, Совершенный/Хвостатый плащ, Шар,
Мудреца, Шесть Путей и ранние глаза — они либо фиксированы, либо относятся к другим этапам.

### 3.6 Deep Dark / Ancient City

Фиксированно Варденом: Мудрец, Совершенный плащ, 8 Врат, Шесть Пути после дракона.

Случайный пул Ancient City:

| Семейство | weight | Примечание |
|---|---:|---|
| `scroll_dharma_eye` | 1 | Чтение требует `warden` |
| `scroll_*` Дхармы | 2 | То же требование |
| `scroll_tailed_ball` | 1 | Требует `warden` + Совершенный плащ |
| `scroll_seal_break` | 1 | Требует `warden` + сосуд |
| `scroll_izanagi`/`izanami`/`kotoamatsukami` | 1–2 | Повторный шанс late-art |

Chance 0.3, luck 0.08. Удалить ранние глаза, мультиклон, Печать II, Риннеган, Мудреца и Шесть Путей.

### 3.7 Рыбалка

Только ранние техники:

| item | weight |
|---|---:|
| `scroll_multi_shadow_clone` | 6 |
| `technique_scroll` | 5 |
| `scroll_rasengan` | 4 |
| `scroll_sharingan` | 3 |
| `scroll_byakugan` | 3 |

Chance 0.02. Удалить Врата, Сагу, Расенсюрикен, Изанами, Риннеган, Чибаку, Камуи, Кирин,
Котоамацуками и Сенриган.

## 4. Защита от обхода через пулы

| Свиток | Текущий pool | Предлагаемый pool |
|---|---|---|
| `scroll_sharingan` | Камуи, Аматэрасу, Кагуцути, Сусаноо, Цукуёми, Изанаги/Изанами, Кирин | Пусто; искусства имеют отдельные свитки |
| `scroll_sage_mode` | Печать II, сосуд, плащи, Шар, Разрыв | Пусто; Сага выдаётся только Варденом |
| `scroll_tailed_cloak` | Шар, Разделённый плащ | Пусто; награда Визера |
| `scroll_seal_vessel` | Разрыв печати | Пусто; Разрыв относится к Deep Dark |
| `scroll_eight_gates` | Павлин/Тигр/Слон | Только Павлин; Тигр/Слон имеют отдельные поздние свитки |
| `scroll_senrigan` | Все техники Сенригана | Оставить: один этап |
| `scroll_tenseigan` | Все техники Тенсейгана | Оставить: один этап + гейт дракона |
| `scroll_dharma_eye` | Все техники Дхармы | Оставить: один этап + гейт Вардена |

## 5. Проверки при чтении поздних свитков

| Семейство | Требуемый майлстоун |
|---|---|
| Камуи / Камуи-фаза / Павлин | `elder_guardian` |
| Тигр / Слон / Хвостатый плащ / Аматэрасу / Кагуцути / Сусаноо / Цукуёми | `wither` |
| Расенсюрикен / Риннеган / Тенсейган / сосуд / Разделённый плащ / Чибаку / Кирин / Изанаги / Изанами / Котоамацуками | `ender_dragon` |
| Дхарма / Шар / Разрыв печати | `warden` |
| Шесть Путей | `six_paths_dragon` + `warden_six_paths` |

Свиток не тратится, если майлстоун отсутствует. Это защищает от торговли поздним знанием.

## 6. Полная таблица scroll-семейств (историческая схема)

> Таблица ниже фиксирует первоначальный план, а не фактические источники и гейты. Актуализация всех
> старых строк — в §9.

| item / семейство | База | Pool после правки | Где находится | Гейт чтения |
|---|---|---|---|---|
| `scroll_rasengan` | — | — | Tier1/Tier2/fishing | — |
| `scroll_rasenshuriken` | `rasengan` | — | Только дракон | `ender_dragon` |
| `scroll_eight_gates` | — | `gate_peacock` | Tier2 | — |
| `scroll_gate_peacock` | `eight_gates` | — | Древний страж | `elder_guardian` |
| `scroll_gate_tiger` | `eight_gates` | — | Визер | `wither` |
| `scroll_gate_elephant` | `eight_gates` | — | Визер | `wither` |
| `scroll_kamui` | `sharingan` | Nether chests (w3) | Сундуки Нижнего мира; торговля (64) | `elder_guardian` |
| `scroll_kamui_phasing` | `sharingan` | Nether chests (w2) | Древний страж, сундуки Нижнего мира | `elder_guardian` |
| `scroll_amaterasu` | `sharingan` | — | Визер/End | `wither` |
| `scroll_kagutsuchi` | `sharingan` | — | End | `wither` |
| `scroll_susanoo` | `sharingan` | — | Визер/End | `wither` |
| `scroll_tsukuyomi` | `sharingan` | — | Визер/End | `wither` |
| `scroll_izanagi` | `sharingan` | — | End/Ancient City | `ender_dragon` |
| `scroll_izanami` | `sharingan` | — | End/Ancient City | `ender_dragon` |
| `scroll_sage_mode` | `senjutsu_charging` | — | Только Варден | `warden` |
| `scroll_kirin` | `lightning_mode` | — | End | `ender_dragon` |
| `scroll_rinnegan` | `sharingan` | — | Только дракон | `ender_dragon` |
| `scroll_chibaku_tensei` | `rinnegan` | — | End | `ender_dragon` |
| `scroll_sharingan` | — | — | Tier1/Tier2/fishing | — |
| `scroll_byakugan` | — | — | Tier1/Tier2/fishing | — |
| `scroll_senrigan` | — | Все `senrigan_*` | Tier2 | — |
| `scroll_senrigan_*` | `senrigan` | — | Tier2 | — |
| `scroll_kotoamatsukami` | `sharingan` | — | End/Ancient City | `ender_dragon` |
| `scroll_six_paths_mode` | OR `rinnegan`/`tenseigan` в `firstMissingBase` (единственного base нет) | — | Только дракон + Варден | оба майлстоуна |
| `scroll_multi_shadow_clone` | `shadow_clone` | — | Tier1/Tier2/fishing | — |
| `scroll_curse_seal_two` | `curse_seal_one` | — | Только Overworld: Tier1/Tier2/структуры | — |
| `scroll_seal_vessel` | По новому дереву: `tailed_cloak` | — | End | `ender_dragon` |
| `scroll_seal_break` | `seal_vessel` | — | Ancient City | `warden` |
| `scroll_perfect_cloak` | `tailed_cloak` | — | Только Варден | `warden` |
| `scroll_tailed_cloak` | `chakra_cloak` | — | Только Визер | `wither` |
| `scroll_tailed_ball` | `tailed_cloak` | — | Ancient City | `warden` |
| `scroll_divided_cloak` | `tailed_cloak` | — | End | `ender_dragon` |
| `scroll_tenseigan` | `byakugan` | Все техники Тенсейгана | End | `ender_dragon` |
| `scroll_*` Тенсейгана | `tenseigan` | — | End | `ender_dragon` |
| `scroll_dharma_eye` | — | Все техники Дхармы | Ancient City | `warden` |
| `scroll_*` Дхармы | `dharma_eye` | — | Ancient City | `warden` |
| `scroll_chakra`/`stamina`/`vitality`/`strength` | stat | — | Ранний лут | — |
| `scroll_chakra_regen`/`stamina_regen` | stat | — | Ранний лут | — |
| `scroll_workbench` | utility | — | Ранние структуры | — |

Стат-свитки (`scroll_chakra`, `scroll_chakra_regen`, `scroll_stamina`, `scroll_stamina_regen`,
`scroll_strength`, `scroll_vitality`) — **только лут**: их рецепты удалены 29.11.2026, потому что
`StatScrollItem` задуман как находка, а не покупка/крафт. `scroll_workbench` и `treasure_map`
остаются крафтящимися утилитами.
| `technique_scroll` | practice | — | Tier1/fishing | — |

Примечание к исторической таблице: босс-майлстоуны из столбца выше не являются текущим гейтом
Тенсейгана или Дхармы. Тенсейган продаётся за 80/96 и падает только в End City; Дхарма продаётся
за 80/96 и падает только в Ancient City / ice box. Риннеган в явном луте отсутствует, а Шесть Путей
получаются через rare-торговлю или автоматически после двух майлстоунов. Подробности — §9.

## 7. Конкретные изменения JSON

| Файл | Изменение |
|---|---|
| `scrolls_tier1.json` | Добавить Печать II, Sharingan, Byakugan, workbench |
| `scrolls_tier2.json` | Разделить на Overworld и Nether pre-Wither пулы; Печать II и Сенриган оставить только в Overworld-части |
| `scrolls_boss_guardian.json` | Оставить Камуи-фазу и Павлина; убрать сосуд, Совершенный и Хвостатый плащи |
| `scrolls_boss_wither.json` | Оставить Тигра/Слона/Мангэкё; убрать Сагу и Шар |
| `scrolls_boss_dragon.json` | Убрать случайные свитки; награды выдаёт `BossMilestoneEvents` |
| `scrolls_boss_warden.json` | Убрать случайные свитки; награды выдаёт `BossMilestoneEvents` |
| `scrolls_end.json` | Оставить End-пул; убрать фиксированные и ранние свитки |
| `scrolls_tier3.json` | Разделить на End City, Ancient City и прочие late-структуры; сейчас один файл смешивает миры |
| `scrolls_fishing.json` | Оставить только ранние техники |
| `dungeons.json` | Убрать свитки из глобального пула «любой сундук», иначе late-миры снова получают ранние/поздние обходы |
| `trial_rewards.json` | Оставить ранние техники |
| `archaeology_rare.json` | Оставить ранние техники |

## 8. Проверки

- В Tier1/fishing нет `scroll_six_paths_mode`, `scroll_rinnegan`, `scroll_sage_mode`,
  `scroll_tenseigan`, `scroll_dharma_eye`, `scroll_perfect_cloak`.
- В случайных пулах нет `scroll_six_paths_mode`.
- Пулы Sharingan/Sage/Tailed Cloak/Seal Vessel не раскрывают поздние техники.
- Каждый поздний свиток имеет явный гейт чтения.
- Мечи Тумана не выпадают с Вардена без личного `wither_sword_unlock` (Визер ≥33%;
  старый мировой `witherDefeated` больше не используется).
- После установки флага шанс остаётся 10%, а не превращается в гарантированный дроп.
- Chance/weights утверждаются после плейтеста; возможно добавить pity для Печати II.

## 9. Актуализация источников (27.11.2026)

Разделы 1–8 выше — **историческая схема**. Примечание покрывает все старые строки: формулировки
«только дракон», «только Варден», списки End/Tier3/fishing/боссов, веса и шансы там не описывают
текущий код. Босс-майлстоуны выдаются флагами; предметных наград за них нет, кроме отдельного
автоматического знания Шести Путей после двух флагов.

| Свиток | Фактические источники | Чего в явном виде нет |
|---|---|---|
| `scroll_rinnegan` | библиотекарь L5 — 80 изумрудов; странствующий торговец (rare) — 96 | End/Tier3/fishing/боссы |
| `scroll_six_paths_mode` | странствующий торговец (rare) — 96; автоматическое знание после `six_paths_dragon` + `warden_six_paths` | библиотекарь, End/Tier3/fishing/босс-лут |
| `scroll_tenseigan` | библиотекарь L5 — 80; странствующий торговец — 96; End City: вес 1/44, chance 0.6, luck 0.10 (≈1.36% за сундук без Luck) | Tier3/fishing/боссы; драконий гейт |
| `scroll_dharma_eye` | библиотекарь L5 — 80; странствующий торговец — 96; Ancient City / ice box: вес 1/25, chance 0.3, luck 0.08 (1.2% за сундук без Luck) | End/fishing/боссы; гейт Вардена |

`AddLootModifier` сначала проверяет общий шанс с учётом Luck, затем выбирает один предмет по весу.
`technique_scroll` даёт только скидку/практику и не выдаёт знание позднего свитка.
Upkeep Риннегана также не плоский `0.5`: `ModeResourceCurve` использует `0.12 / 0.004`, tau 90 с.
