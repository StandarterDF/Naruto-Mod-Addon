# Каталог режимов, стоек и трансформаций

Короткий индекс. Источник истины — код (`ComboLayout.java`, `ComboGroup.java`, классы `*Ability.java`);
старые заметки и `lang` могут расходиться. id даны как реестровые `narutoaddon:<path>` (в Java-константах
часто встречается legacy `narutomod:` — `ToggleState`/`NarutoAbilities.byId` переводят одно в другое).
Вход — фактический код из `ComboLayout`/`ComboGroup` или способ активации. upkeep — чакра/тик и цена
открытия, если есть; иначе «по действию/разовый». Эффект — ключевой. Источник — файл в
`src/main/java/com/sekwah/narutoaddon/` или подробный файл `notes/modes/0N-*.md`.

## 0. Что считается режимом

- **Устойчивая стойка/режим** — `ActivationType.TOGGLE` или флаг/состояние, которое держится и платит
  апкип (режим Мудреца — флаг, Врата — счётчик).
- **Канал (`CHANNELED`)** — держится, пока платится/держится клавиша; это трансформация/стойка, но не
  пункт меню и не устойчивый toggle.
- **Мгновенный каст (`INSTANT`)** — не режим, даже если на время меняет вид/состояние.
- Эффекты зелий, атрибуты брони, ауры, клоны — не режимы.

Каналы и мгновенные касты перечислены отдельно в §7 и в файлах 01–06; они не дублируются как
«режимы».

## 1. Крупные взаимоисключающие режимы тела (`ModeBus`)

Девять major-режимов (девятый — Камуи-фаза, #472). Один за раз. Исключения по `PREREQUISITES`:
хвостатый плащ держит чакра-плащ; проклятая печать II держит I; разделённый и совершенный плащ
держат друг друга. Глаза в `ModeBus` не входят. `hasMajor`/`closeOthers` читают оба toggle-набора
через `ToggleState` и закрывают режим один раз через `ToggleState.deactivate`.
Подробности: [01](01-gates-and-body.md), [02](02-cloaks-and-tailed-beasts.md).

| id | вход | upkeep | ключевой эффект | источник |
| --- | --- | --- | --- | --- |
| `narutoaddon:chakra_cloak` | `2121` | rising chakra curve (открытие 25) | броня +8, урон +4, эффекты; блокирует другие техники | `ChakraCloakAbility.java` |
| `narutoaddon:tailed_cloak` | `3231` | rising chakra curve (открытие 40) | утолщённый плащ, сметает близких; держит чакра-плащ | `TailedCloakAbility.java` |
| `narutoaddon:divided_cloak` | `2131` | rising chakra curve (открытие 20) | покров стороны сосуда, носится с совершенным | `DividedCloakAbility.java` |
| `narutoaddon:perfect_cloak` | `2133` | rising chakra curve (открытие 80) | согласие зверя, две руки чакры; не рассеивает клоны | `PerfectCloakAbility.java` |
| `narutoaddon:curse_seal_one` | `3223` | rising chakra curve (открытие 30) | первый этап проклятой печати | `CurseSealOneAbility.java` |
| `narutoaddon:curse_seal_two` | retoggle `curse_seal_one` | rising chakra curve | второй этап, перерождение тела, полёт | `CurseSealTwoAbility.java` |
| `narutoaddon:six_paths_mode` | `3312` | rising chakra curve + 100 сенина при открытии (75 при открытом Мудреце) | режим Шести Путей, орбы 2→8 | `SixPathsModeAbility.java` |
| `narutoaddon:lightning_mode` | `2231` | rising chakra curve | молниеносный режим, ответный разряд | `LightningModeAbility.java` |
| `narutoaddon:kamui_phasing` | `1131` | rising chakra curve; лимит 120 с | фазирование через блоки; девятый major | `KamuiPhaseAbility.java` |

`rising chakra curve` — `ModeResourceCurve.currentDrainPerSecond`: `B + K·(strain + t/(1+m))`,
где `B` и `K` — проценты пула, а не плоская цена за тик. Точные строки кривых — в Java и
`tools/mode_forecast.py`.

### 1.1. Слоты и auxiliary-линия

Независимых слота четыре: **body** (9 major из §1), **eye** (6 глаз из §2), **auxiliary** и
**state**. Auxiliary занимают `gudodama_form`, `susanoo` и `susanoo_kagutsuchi`: одновременно
стоит только одна линия — Гудодама **или** Сусаноо с Кагуцути. Гудодама стакается с любым body
(платится орбами Шести Путей), но не с Сусаноо/Кагуцути; Кагуцути — вторая ступень Сусаноо и
сохраняет его как предпосылку. Arbitrage вызывается в обеих точках включения (меню —
`ServerAbilityActivatePacket`, клавиши — `ToggleGate`) через
`ModeSynergyRules.closeConflictingAux`; повторное нажатие сначала обрабатывает `Ability.Retoggle`.
Мудрец и Врата — **state** для слотов (`ModeBus` их не закрывает и они не закрывают major-режимы).
Для вклада в скорость, однако, `ModeHasteRules` считает Мудреца **телом** (+0.80 attack/+2 haste),
а Врата — отдельным каналом поверх тела: это классификация вклада в атаку, а не слот ModeBus.
Классификация — `abilities/ModeSynergyRules.java` и `abilities/ModeHasteRules.java`, детали —
[mode-synergies.md](../research/progression/mode-synergies.md).

## 2. Глаза (додзюцу)

Только один глаз за раз (`AbstractDojutsuAbility`). Горят вместе с любым плащом/режимом тела.
Подробности: [04](04-sharingan-and-rinnegan.md), [05](05-byakugan-dharma-tenseigan.md),
[06](06-senrigan-and-space.md).

| id | вход | upkeep | ключевой эффект | источник |
| --- | --- | --- | --- | --- |
| `narutoaddon:sharingan` | `122` | rising chakra curve | Шаринган, предвидение, напряжение | `SharinganAbility.java` |
| `narutoaddon:byakugan` | `313` | rising chakra curve | Бьякуган, рентген, Мягкий кулак | `ByakuganAbility.java` |
| `narutoaddon:rinnegan` | `321` | rising chakra curve (0 при Шести Путях) | Риннеган, притяжение/отталкивание | `RinneganAbility.java` |
| `narutoaddon:senrigan` | `323` | rising chakra curve | Сенриган, пространственное зрение | `SenriganAbility.java` |
| `narutoaddon:dharma_eye` | `322` | rising chakra curve | Глаз Дхармы, пространство/размер | `DharmaEyeAbility.java` |
| `narutoaddon:tenseigan` | `331` | rising chakra curve | Тенсейган, полёт, гравитация | `TenseiganAbility.java` |

## 3. Плащи и звериный покров

Плащи см. §1. Здесь — связанные трансформации/ресурсы. Подробности: [02](02-cloaks-and-tailed-beasts.md).

| id | тип | вход | upkeep | ключевой эффект | источник |
| --- | --- | --- | --- | --- | --- |
| `narutoaddon:tailed_ball` | channeled | `3213` | 0.5/тик (открытие 80) | шар хвостатого зверя | `TailedBallAbility.java` |
| `narutoaddon:seal_vessel` | instant (ритуал) | `2122` | разовый 190 | печать-сосуд, целостность | `SealVesselAbility.java` |
| `narutoaddon:seal_break` | instant | `2132` | разовый | разрыв печати, свип каждые 20 тиков | `SealBreakAbility.java` |
| `narutoaddon:beast_carry` | toggle | `23112` | 0.15/тик × вес | переноска существа | `BeastCarryAbility.java` |

## 4. Устойчивые трансформации тела (toggle/флаги)

| id | тип | вход | upkeep | ключевой эффект | источник |
| --- | --- | --- | --- | --- | --- |
| `narutoaddon:eight_gates` | флаг-счётчик (не toggle) | `2323` (tap/hold) | экспоненциальный HP-дренаж | Врата, ступенчатый бафф, урон по HP | `EightGatesAbility.java` |
| `narutoaddon:henge` | instant, длительность | `212` | разовый | облик существа, `isHenged` на время | `HengeJutsuAbility.java` |
| `narutoaddon:size_expansion` | toggle | `3131` | 0.35/тик | увеличение размера тела | `SizeExpansionAbility.java` |
| `narutoaddon:gudodama_form` | toggle (aux) | `3113` (shift) | rising chakra curve + 1 орб/3.5 с | форма сферы Истины; стакается с body, не с Сусаноо | `GudodamaFormAbility.java` |
| `narutoaddon:susanoo` | toggle (aux) | `3321` (click) | rising chakra curve (открытие 60) | Сусаноо, рёбра бога; не с Гудодамой | `SusanooAbility.java` |
| `narutoaddon:susanoo_kagutsuchi` | toggle (aux, retoggle) | retoggle `susanoo` | rising chakra curve (открытие 25) | вторая ступень Сусаноо, держит его как предпосылку | `SusanooKagutsuchiAbility.java` |
| `narutoaddon:body_adaptation` | toggle | `312` | по действию | адаптация тела к среде | `BodyAdaptationAbility.java` |
| `narutoaddon:sage_mode` | флаг `isSageMode` | `2332` | сенин/тик | режим Мудреца | `SageModeAbility.java` |

## 5. Боевые стойки (toggle)

| id | вход | upkeep | ключевой эффект | источник |
| --- | --- | --- | --- | --- |
| `narutoaddon:kamae` | `333` | по действию | три стойки меча | `KamaeAbility.java` |
| `narutoaddon:chakra_fist` | `2` | по действию | чакра на руках, добыча ×2.5, урон | `ChakraFistAbility.java` |
| `narutoaddon:juken_stance` | `3112` (см. 05) | 0.03/тик | стойка мягкого кулака | `JukenStanceAbility.java` |
| `narutoaddon:elemental_edge` | `213` | 0.2/тик | элемент в клинке | `ElementalEdgeAbility.java` |
| `narutoaddon:drunken_fist` | `332` | 0.15 стамины/тик | пьяный кулак | `DrunkenFistAbility.java` |
| `narutoaddon:palm_block` | `33` | 0.15/тик | открытая ладонь | `PalmBlockAbility.java` |
| `narutoaddon:water_hand` | `211` hold (тап — `water_wave`) | 0.1 стамины/тик (открытие 15) | водяная стойка: +2 reach, толчок 0.6, +25% по мобам ада, вода/дельфинья грация/сопротивление огню, ходьба по лаве | `WaterHandAbility.java` |
| `narutoaddon:flame_fist` | `133` hold (тап — `flame_wave`) | 0.1 стамины/тик (открытие 15) | огненная стойка: удар и ответный удар моба поджигают на 3 с; Fire Resistance не выдаётся | `FlameFistAbility.java` |
| `narutoaddon:bleeding_blade` | `2331` | 0.1/тик | кровоточащий порез | `BleedingBladeAbility.java` |
| `narutoaddon:outer_armor` | `3121` (click) | 0.4/тик | внешняя броня + полёт | `OuterPathArmorAbility.java` |
| `narutoaddon:projectile_reflect` | `3121` (click) | 0.4/тик | отражение снарядов | `ProjectileReflectAbility.java` |
| `narutoaddon:otsutsuki_will` | `3321` (click) | 1.0/тик | воля Оцуцуки | `OtsutsukiWillAbility.java` |
| `narutoaddon:gudodama_guard` | `2313` | 0.2/тик | щит из сфер Истины | `GudodamaGuardAbility.java` |

У `water_hand` и `flame_fist` удержание — **жест включения/выключения `TOGGLE`**, а не канал:
после срабатывания клавишу можно отпустить, повторное удержание выключает стойку. `Shift` не
используется. Тап тех же комбо запускает `water_wave`/`flame_wave` (`INSTANT`); оба плеча пары
открываются одним узлом стойки, новых узлов нет.

## 6. Вспомогательные toggle-состояния

| id | вход | upkeep | ключевой эффект | источник |
| --- | --- | --- | --- | --- |
| `narutoaddon:water_walk` | `3` | 0.12/0.1/1.0 по ситуации | ходьба по воде | `WaterWalkAbility.java` |
| `narutoaddon:chakra_adhesion` | `23` | 0.15/тик | прилипание к стенам | `ChakraAdhesionAbility.java` |
| `narutoaddon:chakra_regeneration` | `222` | по действию | регенерация чакры | `ChakraRegenerationAbility.java` |
| `narutoaddon:silence` | `111` | по действию | подавление шума | `SilenceAbility.java` |
| `narutoaddon:item_attraction` | `3121` (shift) | 0.1 + 0.5*items/тик | притяжение предметов | `ItemAttractionAbility.java` |
| `narutoaddon:ore_vein_mining` | `2312` | 0.05/тик | жила руды | `OreVeinMiningAbility.java` |
| `narutoaddon:wide_dig` | `311` | по действию | широкая копка 3×3 | `WideDigAbility.java` |
| `narutoaddon:clone_sacrifice` | `1223` | 0.2/тик | подмена жизнью клона | `CloneSacrificeAbility.java` |
| `narutoaddon:clone_sparring` | `2211` | 0.4/тик | спарринг с клоном | `CloneSparringAbility.java` |
| `narutoaddon:senrigan_deathmark` | `3112` (shift) | 0 | метка смерти | `SenriganDeathmarkAbility.java` |
| `narutoaddon:senrigan_evasion` | `3121` (click) | 0.5/тик + 5/удар | уклонение от снарядов | `SenriganEvasionAbility.java` |
| `narutoaddon:senrigan_flight` | `3321` (click) | 0.3/тик только пока тело висит в воздухе; ходьба, прыжок, падение — 0 | левитация | `SenriganFlightAbility.java` |
| `narutoaddon:senrigan_freecam` | `3113` (shift) | 2.0/тик | свободная камера | `SenriganFreecamAbility.java` |
| `narutoaddon:senrigan_guidance` | `3321` (shift) | 0.4/тик | наведение атак | `SenriganGuidanceAbility.java` |

## 7. Не режимы, но легко спутать

- **Каналы (`CHANNELED`)**: `tailed_ball`, `size_shift`, `senjutsu_charging`, `eight_gates`, `kamui`,
  `chibaku_tensei`, `momoshiki_absorption`, `universal_force`, `outer_chains`, `chakra_transfer`,
  `rinnegan_prison`, `sewing_lock`, `space_drill`, `zero_gravity`, `golden_wheel`, `gravity_drill`,
  `orb_shot`, `yin_yang_heal`, `limbo`, `rotation`, `chakra_grip`, `sixty_four_palms`,
  `byakugan_farsight`, `telekinesis_loot`, `size_shift` — держатся, пока платится/держится клавиша;
  это не toggle-пункты меню.
- **Мгновенные касты (`INSTANT`)**: `water_wave` (`211` tap), `flame_wave` (`133` tap), `henge`,
  `seal_vessel`, `seal_break`, `kamui` (шаг/затяг), `dimension_step`, `dimension_banish`,
  `sewing_pocket`, `armor_collapse`, `space_drill` (tap), `black_rod_throw`, `cube_summon`,
  `amaterasu` (тап), `kagutsuchi`, `tsukuyomi`, `izanagi`, `kotoamatsukami`, `illusory_double`,
  `limbo`, `asura_missiles`, `naraka_path`, `rinnegan_prison` (тап), `universal_force` (тап),
  `outer_chains` (tap), `chibaku_tensei` (tap) — не режимы, даже если меняют состояние на время.
- **Флаги, а не тогглы**: `INinjaData#isSageMode`, `isHenged`, `getGateCount()`, целостность сосуда,
  `sixPathsOrbs`, `sealVesselIntegrity`.
- **Ресурсы**: чакра, стамина, сенин, целостность сосуда, орбы.
- **Интерфейс `Ability.Toggled`** сам по себе не делает технику режимом — он только добавляет
  `performToggleClient`.
- **Ауры/эффекты/атрибуты брони** и клоны — не режимы.

## 8. Подробные разборы

- [01 — Врата и тело](01-gates-and-body.md)
- [02 — Плащи и хвостатые звери](02-cloaks-and-tailed-beasts.md)
- [03 — Мудрец и Шесть Путей](03-sage-and-six-paths.md)
- [04 — Шаринган и Риннеган](04-sharingan-and-rinnegan.md)
- [05 — Бьякуган, Дхарма, Тенсейган](05-byakugan-dharma-tenseigan.md)
- [06 — Сенриган и пространство](06-senrigan-and-space.md)
- [07 — Прочие режимы](07-other-modes.md)
- [08 — Количественные метрики силы режимов](08-mode-metrics.md)
- [Сравнение режимов](../mode-comparison.md)

## 9. Источники

- Взаимоисключающие правила — `abilities/ModeBus.java`.
- Слоты body/eye/aux/state и auxiliary-арбитраж — `abilities/ModeSynergyRules.java`.
- Проверка «включено ли» — `abilities/ToggleState.java`.
- Глаза — `abilities/jutsus/AbstractDojutsuAbility.java`.
- HUD-строка режимов — `client/ModeHudOverlay.java`.
- Врата — `abilities/jutsus/EightGatesAbility.java`, `events/PlayerEvents`.
- Мудрец — `abilities/jutsus/SageModeAbility.java`, `SenjutsuChargingAbility.java`,
  `events/SageModeEvents.java`.
- Шесть Путей — `abilities/jutsus/SixPathsModeAbility.java`, `events/SixPathsEsotericEvents.java`.
- Хвостатые плащи — `abilities/jutsus/TailedCloakAbility.java`, `events/TailedBeastEvents.java`.
- Сенриган — `abilities/jutsus/Senrigan*.java`, `client/Senrigan*.java`.
- Камуи-фаза — `abilities/jutsus/KamuiPhaseAbility.java`, `mixin/*Phasing*`.
