# TODO — глобальный список изменений аддона

Сводка по `notes/research/` и `notes/`: баланс, техники, ачивки, режимы.
Статус — только то, что зафиксировано в документах. Java/ресурсы/`docs/` не менялись.

> **Актуальный статус работ — доска Kanban** (`narutomod-addon`, MCP `http://127.0.0.1:34535/mcp?project=narutomod-addon`), а не чекбоксы ниже: файл — исторический снимок research-планов на ноябрь 2026 и с тех пор не синхронизируется.

Легенда: ✅ утверждено (делать) · 🟡 proposal (нужно утверждение чисел) ·
🔵 реализовано (уже в коде) · ⏸ отложено · 💡 идея/бэклог (не утверждено) ·
⚠️ конфликт (старый документ противоречит новому — смотреть новый).

Главный файл очереди работ: `notes/research/progression/balance-change-plan.md`.
Все пункты ниже — его детализация и смежные планы.

---

## 0. Пакет багов от Кратоса (13.12.2026) — доска Kanban

Создано 15 карточек: 625–639 на досках «Режимы», «Техники», «Оружие и предметы»,
«Интерфейс и прогрессия», «Восемь врат», «Додзюцу». Ниже — что сделано в коде и что ждёт ответа владельца.

| № | Карточка | Статус |
| --- | --- | --- |
| 625 | Проклятая печать I: окно на 0 освоения (~20 мин → 5–10) | сделано: база `0.09`, рампа `0.009` |
| 626 | Гендзюцу «в никуда» + имя цели в сообщении | сделано: гейт `canStartChannel`, `logInChat=false`, сообщение только по факту |
| 627 | Колчаны Supplementaries и других модов | сделано: `compat/QuiverCompat` (NBT-скан без жёсткой зависимости) |
| 628 | Рыбалка: чакра-печати ×2 | сделано: `catch_gear.json` weight 4 → 8 |
| 629 | Сенриган: убрать «Структуры рядом» из чата | сделано: чат-строка и её хелперы удалены, маркеры остались |
| 630 | Ауры Врат: первые — зелёные | сделано: 8 отдельных цветов (зелёный→синий→жёлтый→оранжевый→красный→фиолетовый→пурпурный→багровый) |
| 631 | Пассивное восстановление усталости режимов ×10 медленнее | сделано: `NinjaData#REST_STRETCH = 10` |
| 632 | Гендзюцу: повторное наложение складывало длительность | сделано: повторный каст того же кастера не продлевает |
| 633 | Клоны кидают кунаи из Curios | сделано: клон копирует кунаи (инвентарь+Curios, ≤32) и метает их, когда руки пусты; кунаи владельца не тратятся |
| 634 | Сброс тела Орочимару: 75 % → 20 %, на старте 5 % | сделано: `STRAIN_RELIEF` 0.05 → 0.20 |
| 635 | Точильный камень чакры: два комбо | сделано: удалена CVCC-копия `chakra_whetstone` (1211), VBVV `field_repair` (2322) остался; узел `ken_field_repair` |
| 636 | Клоны с луком подходят вплотную | сделано: держат полосу 10–20 блоков, отходят при сближении, LOS влияет только на выстрел |
| 637 | Огненное дыхание: урон +25 %, минимум 8 на 0 % | сделано: `8→22.5` (макс. поднят на 25 %, минимум на 0 % — 8) |
| 638 | Огненный шар поджигает кастера и союзников | сделано: `Friends.isOwnSide` фильтрует и поджог, и урон |
| 639 | Leap на воде | сделано: вода/поверхность воды считается опорой |

### 0.1. Врата: поступенчатое освоение (карточка 640, 13.12.2026)

- **Лестница на 0 %:** 10:00 / 6:54 / 4:46 / 3:18 / 2:17 / 1:34 / 1:05 / 0:45 (было 7.5 ч / 2.5 ч / …).
- **Свой делитель у каждой ступени:** врата 1-3 → `1/(1-m/0.95)` (на 95 % ∞ — не жгут), 4-7 →
  `1+5u²` (на 95 % ×6 вместо ×4, поднято в 1.5 раза), 8 → `1+3u²` (остаются 3:00).
- **Бесплатные врата не считаются удержанием:** пока открыты только 1-3 на 95 %, часы удержания
  и `gateStrain` стоят, а strain остывает; открытие 4-х начинает отсчёт с нуля.
- Окна на 95 %: ∞ / ∞ / ∞ / 19:46 / 13:39 / 9:26 / 6:31 / 3:00.
- Проверка: `tools/gate_forecast.py --check`, `verify_all.py` 14/14 PASS.
- Известный край: чуть ниже порога (например 94 %) первые врата живут ~16 ч; если носить их час,
  а потом открыть 4-е, унаследованный strain может убить сразу — это прежняя механика остатка,
  не новая.

### 0.2. Пакет от Кратоса (14.12.2026) — 11 правок одним заходом

| # | Запрос | Что сделано |
| --- | --- | --- |
| 641 | Ходьба по лаве «работает без Водяной руки» | лава включается **только** парой `water_walk` + `water_hand`: пробы и миксины проверяют оба тогла, у клона отдельный флаг `DATA_LAVA_WALKING` |
| 642 | Проваливание в лаву при ходьбе | `mixin/common/LiquidBlockSurfaceMixin` подменяет ванильную `STABLE_SHAPE` (0..8/16) реальной высотой жидкости (`fluid.getHeight`, у источника ≈0.888) |
| 643 | Полёт Сенригана жрёт чакру на земле | списание и освоение только когда тело реально висит в воздухе: `flying` включён **и** `!onGround()` (ходьба, прыжок, падение, плавание, зелье левитации — бесплатно); прогноз в `NinjaData#updateModeForecast` использует тот же `SenriganFlightAbility#isHoldingUp` |
| 644 | Аматэрасу/Кото неудобно нажимать | `1323` = Аматэрасу с Шаринганом (дыхание — удержание), `3113` Шаринган = тап Котоамацуками, шифт Кагуцути; `3321` Шаринган только Сусано |
| 645 | Нужна техника «чакра верстак» | `ChakraWorkbenchAbility` (`1211`, 10 чакры, ванильный `CraftingMenu` с поддельным `ContainerLevelAccess`), узел `space_workbench` 10 очков за `space_anchor`; предмет `scroll_workbench` удалён из Java, рецептов и трёх лут-таблиц |
| 646 | Рудокоп не берёт руду под камнем | `OreExcavationJutsuAbility#collectVeins` при не-руде в прицеле ищет ближайшую руду в кубе 5 блоков вокруг точки взгляда; если в прицеле руда, которую инструмент не берёт — отказ |
| 647 | Сцепление чакрой слишком медленное | `0.14 + 0.16 × mastery` (0.30 бл/тик на мастере вместо 0.20) |
| 648 | Чакра-нить на отдельной клавише | `ClientChakraThreadHandler` + `AddonKeyMappings`, по умолчанию `R`, удержание START/STOP; из комбо `23` нить убрана |
| 649 | Два тоста за одно действие | у 15 дублей-ачивок выставлены `show_toast: false`, у каждой группы остался один видимый тост |
| 650 | Котоамацуками слишком короткое | 30 минут база (`36000`), до 45 (`54000`) с освоением; КД 10 минут прежний; приручения нет — моб лишь не атакует кастера |
| 651 | Фазовое тело Камуи почти не ест чакру | строка `ModeResourceCurve` поднята с `0.25 % / 0.016 %` до `1.0 % / 0.05 %`: 1 % максимума чакры в секунду на старте (0.05 %/тик) плюс 0.05 %/с каждую секунду, освоение замедляет рост вдвое на мастере; для `kamui_phase` и `kamui_phasing`; заодно убран двойной скидочный множитель Мудреца в `KamuiPhaseAbility` (было ×0.64 вместо ×0.8) |

Проверка: `verify_all.py` — 14/14 PASS, 607 JSON-ресурсов парсятся, дублей тостов не осталось.
Компиляция и игра — за владельцем (агент Gradle не запускает).

---

## 1. Баланс, прогрессия, экономика (ядро, ✅/🟡)

Источник правды: `notes/research/progression/balance-change-plan.md` (фазы P0–P3).
Детали: `chakra-economy.md`, `gates-rework.md`, `mode-synergies.md`, `loot-plan.md`,
`progression-plan.md`, `branch-gating.md`, `technical-plan.md`, `playthrough.md`,
`notes/research/mode-balance/balance-explained.md`.

### P0 — безопасность и обходы (✅)
- [x] Safety-закрытие Врат на 1 HP; 8 Врата не закрываются вручную; стамина гасит только burst — `balance-change-plan.md §0.1`, `gates-rework.md §6`.
- [x] Персональный гейт мечей Тумана: `wither_sword_unlock` за ≥33% урона по Визеру (не мировой флаг); проверка в `GreatSwordDrops` до броска 10% — `balance-change-plan.md §0.2`, `loot-plan.md §2.1`, `technical-plan.md §3.4`.
- [x] Строгая покупка узлов: `canPurchaseUnlock` на сервере до `spendPoints`; disabled-узел с причиной — `balance-change-plan.md §0.3`, `technical-plan.md §4.5`.

### P1 — прогрессия и лут (✅/🟡)
- [x] `ProgressionRules` + legacy (`legacyGateCap`, `legacyModeExceptions`, `progressionVersion`) — `technical-plan.md §1, §3`.
- [x] Участие в убийстве босса ≥15% (клоны/снаряды — владельцу); Визер для мечей ≥33% — `technical-plan.md §2`, `balance-change-plan.md §1.2`.
- [x] Награды боссов — флагами, а не свитками: победил → можешь прокачать в меню; очки тратятся как обычно — `loot-plan.md §1–2`, `technical-plan.md §6`, `balance-change-plan.md §1.3`. — код наград готов (#452)
- [x] Лут и свитки по мирам; 8 Врат больше не награда Визера — `loot-plan.md §3–7`.
- [x] Branch gating: tier 1–4 для 193 unlock-узлов, 22 ветки — `branch-gating.md`, `technical-plan.md §10`.
- [x] Растущий расход режимов `drain(t) = B + K·(s0 + t/(1+m))` вместо flat-upkeep; окна 10+ / 5–7.5 мин; проверка `tools/mode_forecast.py` — `chakra-economy.md §2`, `balance-change-plan.md §2.1`.
- [x] Остаточное напряжение и отдых: `strain`, `tau` 30/60/90–180 с; сон обнуляет `strain`/`gateStrain` + бафф чакры ×3.0 на 30 с — `chakra-economy.md §2.5`, `balance-change-plan.md §2.2`.
- [x] Размер пула: дерево даёт 830+6 = 836 очков; медитация добавляет к ёмкости 25–100 за живого клона с капом 200 и falloff скорости 0.5 — `chakra-economy.md §6`, `balance-change-plan.md §2.3`.
- [x] Таймер режима `мм:сс` по суммарному запасу; отходняк и отдых в HUD — `chakra-economy.md §7`, `balance-change-plan.md §2.4`.
- [x] Чакра-батареи: слот Curios `chakra_battery`, подпитка upkeep из Curios раньше инвентаря; в HUD отображается суммарный максимум (пул+батарея); батарея остаётся отдельным резервом (тратится последней, не восстанавливается регенерацией, требует перезарядки/переустановки); прогноз таймера батареи всё равно учитывает — `balance-change-plan.md §4.5`, `chakra-economy.md §7`, `technical-plan.md §5`.
- [x] Самехада: списание только за зачисленное; полный меч без плаща отдаёт чакру сам; рост `effectiveMax = 2500·(1+0.5·feedingLevel)` — `balance-change-plan.md §2.5`, `chakra-economy.md §7.2`.
- [x] Книга-путеводитель: журнал подсказок, главы из записок, привязка к игроку, перекрафт с восстановлением — `balance-change-plan.md §5.1`, `technical-plan.md §5`.
- [x] Убрать записку из крафта (рецепт `recipes/ninja_note.json` удалён 26.11.2026): записки только из лута — `balance-change-plan.md §5.1`.

### P1 — Врата (🟡, модель утверждена, числа — proposal)
- [x] Растущий урон с нуля без «окна без урона»; монотонные цели 30ч/10ч/2.5ч/40мин/12мин/7мин/5мин/3мин; формула `scaledElapsed = elapsed/((1+3m)·ramp)` (ноль = 1/4 финала) — `gates-rework.md §3`, `balance-change-plan.md §3.1–3.2`.
- [x] Отходняк Врат `gateStrain` + `gateTau` 60/120/180 с; повторный вход с `effectiveElapsed` — `gates-rework.md §3.5`, `balance-change-plan.md §3.5`.
- [x] Лечение разрешено на всех Вратах (экспонента догоняет сама) — `gates-rework.md §3.4`, `balance-change-plan.md §3.4`.
- [x] HUD Врат: только `Врата VIII`, без чисел — `gates-rework.md §4.3`, `balance-change-plan.md §3.6`.
- [x] Единая складывающаяся система ускорений `ModeHasteRules`: кулак ×1.2→2.5 + haste-очки + attackSpeed, сумма по слотам, капы +4.0/4; Хвостатый бафф до Haste II; тело Шести Путей +0.8/+2; Гудодама-форма +3/+1 — `balance-change-plan.md §3.3`, `gates-rework.md §7`.
- [ ] ⚠️ Старая статическая модель Врат (дрен `0.00833×g²`, смерть за 37.5 с, запрет регена — удалена как устаревшая) — ЗАМЕНЕНА `gates-rework.md`. Не реализовывать старое.

### P2 — сила и совместимость (🟡)
- [x] Финальный ребаланс урона/DR: убрать ModePower с авто-ударов; DR floor ≥×0.35; Шесть Путей (Resistance II, ×0.7/×0.85, реген 5/8 HP/s); Гудодама +3/+3, орб/70т, −2 орба; Камуи — major 120 с; Сенриган без неуязвимости — `balance-explained.md §2–4`, `balance-change-plan.md §4.1`.
- [x] Тенсейган: 9 орбов, бафф OrbShot `(10+15m)→(15+20m)`, радиус `(3+2m)(1+0.10p)→(3.5+2.5m)(1+0.15p)`, реген 75 т, Strength II, Speed I; Truth-Seeking Orbs гасят любой удар от тела ×0.5; Golden Wheel 30/5 т, 40 блоков, радиус 1.5 — `notes/modes/05`, `mode-comparison.md §3.1.1`, `journal/2026-11-27-six-paths-either-eye.md`.
- [x] Дхарма по канону Кокугана (27.11.2026): Strength I + Speed I, входящий ×0.90 / ×0.85 при размере ≥3, адаптация ×0.5 в окне 15 с, урон размера `(scale-1)*2` (+8 на 5×; 12 урона/удар, 57.6 DPS; Perfect + Дхарма — 22 и 159.5), штраф `size_expansion` −25 %, реген 1 HP/4 с при ≥3×, Сукунахикона гасит любые снаряды; Tenseigan не открывается поверх хвостатого плаща, VIII Врата снимают все 4 плаща и блокируют новые — `notes/modes/05`, `mode-comparison.md §3.1.1`.
- [x] Шесть Путей: активный Риннеган **или** Тенсейган (взаимозаменяемы), узел `six_paths_mode`, `scroll_six_paths_mode`, 100 сенина (75 при открытом Мудреце), КД 6000 и майлстоуны `six_paths_dragon` + `warden_six_paths`; закрытие выбранного глаза завершает режим. Ветки: `Шаринган → Риннеган → Шесть Путей` и `Бьякуган → Тенсейган → Шесть Путей`.
- [x] Свиток Риннегана (`scroll_rinnegan`) требуется для покупки узла `eye_rinnegan` (`Skill.SCROLL_GATED`). Источники свитка: сокровищницы городов Энда (`scrolls_end`), рыбалка после вехи Дракона (`fishing_boss_dragon_basics`) и после Визера/Вардена (`fishing_boss_wither_warden_any`). `scroll_tenseigan` и `scroll_dharma_eye` по-прежнему обязательны для своих глаз.
- [x] Паритет получения `scroll_rinnegan`, `scroll_tenseigan` и `scroll_dharma_eye`: библиотекарь L5 — 80 изумрудов, странствующий торговец (rare) — 96. Дополнительно Тенсейган падает в End City (1/44), Дхарма — в Ancient City (1/25); у Риннегана явного лута нет. Тенсейган не требует майлстоуна дракона и Мангэкё.
- [x] Flesh Rupture: 25% с капами 25/8, КД 12 с — `balance-explained.md §5`.
- [x] Water Hand / Flame Fist переработаны в тайдзюцу-пары (27.11.2026): `211`/`133` — тап `water_wave`/`flame_wave` (`INSTANT`), удержание — `water_hand`/`flame_fist` (`TOGGLE`); opening 15 стамины + 0.1/тик, волны 25 стамины / КД 160 тиков; оба плеча открываются прежним узлом, новых узлов нет. Статические проверки пройдены; игровые сценарии — `journal/2026-11-27-water-flame-stances.md`.
- [x] Слоты: 1 body + 1 глаз + 1 aux; Sage — состояние для `ModeBus`, но тело для `ModeHasteRules`; Камуи — 9-й major — `mode-synergies.md §1`, `balance-change-plan.md §4.2`.
- [x] Синергии: Six Paths Sage (ритуал 75, drain 0.30%, сенин ×0.2), Truth-Seeking/Sage Расенсюрикен, allow-list плаща, Storm-Charged Kirin — `mode-synergies.md §6`, `balance-change-plan.md §4.3`.

### P3 — интерфейс, книга, выпуск
- [ ] HUD/lang/debug, `en_us` + `ru_ru`, `notes/WEBChanges.md` (не `docs/`) — `balance-change-plan.md §8`.
- [ ] Плейтест-сценарии и порядок выпуска — `balance-change-plan.md §9`, `technical-plan.md §9`, `playthrough.md`.

### Сделано 27.11.2026
- [x] Снижены пороги веток дерева: Кендзюцу `{0,2,4,8,10,10}` (великие клинки 10, Вакуумный клинок 8), Атлетика `{0,3,4,6,7,7}` (сцепление чакры 6, Water Walk 3), Клоны `{0,5,8,12,16,20}` (обмен с клоном 8).
- [x] Устранено двойное списание чакры стоек (одна стойка в двух наборах) — дедуп по `canonicalModeId`.
- [x] HUD: убрана строка «Нагрузка X с» (strain), оставлены метки режимов и счётчик Врат.
- [x] Таймер чакры: прогноз — корень `E − net·t − a·t²` по запасу (пул+батарея), где `net` = текущий расход − весь устойчивый приток (пассивный реген, броня/чары, клоны-медитация), `a` — половина суммы ramp; flat-строки гасят пассивный реген; у Камуи учитывается своё окно; обновление раз в секунду. Вывод — `мм:сс`; прогноз больше 999 с не показывается (на полном освоении ramp почти плоский, уравнение даёт сотни тысяч секунд, а бар не двигается — такое время никто не потратит).
- [x] Общая нагрузка `commonStrainSeconds`: медленный общий пул, мягко ускоряет рост расхода; сбрасывается сном вместе с mode/gate strain.
- [x] Подзорная труба: ванильная виньетка сохранена, оверлеи режимов поверх.
- [x] Полевой ремонт: из описания убрано упоминание требования «без Шарингана/Риннегана/Шести Путей» (гейт остался).

---

## 2. Ачивки (🟡 proposal, фазы A–D)

Источник: `notes/research/achievements/` (`design.md`, `proposals.md`, `implementation.md`, `current-system.md`).
Текущее состояние: 118 JSON (95 новых достижений в 6 вкладках `techniques/dojutsu/modes/world/secrets` + существующие `ninja`, `recipes`), универсальный триггер `narutoaddon:addon_event` + 5 старых. Язык EN/RU 2843 ключа.

- [x] ~95 новых достижений в 6 вкладках (`ninja`, `techniques`, `dojutsu`, `modes`, `world`, `secrets`); секреты скрытые — `proposals.md §1`, `design.md §4`. (сделано 27.11.2026, вкладок 6) ⚠️ Открыто: 6 или 12 вкладок (`design.md §2.1` vs `proposals.md §0`).
- [x] Новые триггеры: `skill_unlocked`, `dojutsu_opened`, `mode_activated`, `boss_milestone`, `clone_event`, `world_entered`, `utility_used` реализованы через общий `narutoaddon:addon_event`; НЕ навешены `life_saved`, `stat_reached`, `secret_discovered`. (+ `clone_count`, `worker_job`, `absorption`, `sensing`) — `design.md §3.2`, `proposals.md §2`, `implementation.md §3.3`.
- [x] Точки вызова: `BossMilestoneEvents`, `ServerUnlockSkillPacket`, клоны, `ToggleState`/активации, dimension-change — `implementation.md §2.2`.
- [x] Display-less технические узлы; семантика requirements (внешний AND / внутренний OR соблюдены) — `design.md §2.3–2.5`.
- [x] Рамки task/goal/challenge — `design.md §2.6–2.7`, `proposals.md §4`.
- [ ] Награды только через кодовый ledger — `design.md §2.6–2.7`, `proposals.md §4`.
- [ ] Ledger наград: `claimedAchievementRewards: Set<String>` в `NinjaData` + `NarutoAdvancements.onReward` — `proposals.md §4.2`.
- [ ] Бюджет: ~150–200 очков скиллов, ~6–8k XP, без топ-предметов; обмен 10 XP = 1 очко — `proposals.md §4.3`, `design.md §2.7/§6`.
- [ ] Backfill старых миров по состоянию (`advancementBackfillVersion`) — `implementation.md §7`, `proposals.md §6`.
- [x] Миграция: старые id не переименовывать; `ninjaRanksEnabled=false` гасит ранговую ветку (id не тронуты) — `design.md §8`, `proposals.md §6`, `current-system.md §1`.
- [ ] Тесты: `/advancements`, `/reload`, JSON-валидность, lang-ключи, бюджет ≤200, anti-farm — `proposals.md §7`, `implementation.md §6`.
- [ ] Порядок: A — JSON на существующих триггерах; B — новые триггеры + backfill; C — ledger наград; D — секреты — `proposals.md §3`.

---

## 3. Техники и контент (💡 бэклог + 🔵 реализовано + ⏸ отложено)

### Реализовано (не трогать без причины)
- [x] 🔵 Кросс-прогрессия техник: `TechniqueDependencies`, `Mastery.level/rawLevel`, формула `E = Π mᵢ^wᵢ`, смерть −потери, Аматэрасу-зависимости, `NinjaNoteItem` — `notes/research/tasks/cross-tech-progression.md`, `notes/research/CROSS_TECH_PROGRESSION.md`.

### Активно в следующем большом обновлении
- [x] ✅ Нормализация namespace `narutomod:` → `narutoaddon:` + миграция свитков/сохранений — `notes/research/tasks/normalize-ability-namespace.md` (117 классов, скриптом; проверка чтением старых свитков). — wave 1 готова (#457)

### Канонная база для будущих техник
- `notes/research/parts/01–09` — манга-справочник (комбо сверены с кодом 26.11.2026).

---

## 4. Режимы — что осталось

- [x] 🔵 Удаление Джоугана (кроме порталов/кармана/замка → `SewingEvents`); ветки BYAKUGAN/DHARMA/TENSEIGAN; 12 групп комбо ×3 модификатора (таблица — в коде `abilities/ComboLayout.java`); пассивки (`anatomical_scale`, `enemy_chakra_pool` и др.). Осталось: визуальный масштаб других игроков, баланс чисел, lang 36 техник, вики, игровые проверки.
- [ ] Канон/чужие моды как референс: `notes/research/mode-balance/canon-reference.md`, `web-research.md`, `original-mod-reference.md`, `gemini-review.md`.

---

## 5. Notes — что это (справочник, не план)

- `notes/modes/01–08` + `notes/mode-comparison.md`, `notes/mode-metrics` — текущие числа режимов (база для `mode-balance/`).
- `notes/progression.md`, `notes/skills.md` (⚠️ числа чакры +240 устарели — смотреть `chakra-economy.md`), `notes/techniques.md`, `notes/combos.md` (актуальные комбо), `notes/clones.md`, `notes/dojutsu.md`, `notes/friends.md`, `notes/data-sync.md`, `notes/debug.md`.
- `notes/pitfalls.md` — грабли (обязательно читать перед кодом): `pick()` только блоки, миксины `Player`, `noPhysics`, тогглы в двух наборах, `GoalSelector`, SRG-поля Curios, `fence` в структурах, теги биомов, `beard_thin`.
- `notes/reuse.md`, `notes/wiki.md`, `notes/secrets.md`, `notes/build.md` — переиспользование, вики-процесс, сборка.
- `notes/journal/` — история решений (не план). `notes/cookbook/` — рецепты ошибок Forge/Mixin/синка/ассетов.
- `notes/research/parts/01–09` — канонический справочник по стихиям/техникам (комбо сверены с кодом 26.11.2026).

---

## 6. Открытые решения (нужен владелец)

1. Структура вкладок ачивок: 6 или 12 — `achievements/proposals.md §9`.
2. Набор новых триггеров (расхождения design/proposals/implementation) — `achievements/proposals.md §9`.
3. Числа `B`/`K`/`tau`, pool cap 500, diminishing — `balance-change-plan.md §12`.
4. Кривая Врат, `gateTau`, лечение разрешено — `gates-rework.md §11`.
5. Таблица тиров `ModeHasteRules`, кап +4.0 — `balance-change-plan.md §3.3`.
6. Синергии Шести Путей/Расенсюрикена; бафф OrbShot `(15+20m)`/радиус — `mode-synergies.md`, `balance-explained.md §6`.
7. Батареи (слот size 1–2), Самехада (`1+0.5·level`), книга-путеводитель — `balance-change-plan.md §12`.
8. Персональный `wither_sword_unlock` ≥33% — `balance-change-plan.md §12`.
9. Мудрец/печать/плащи: детальные редизайны удалены как устаревшие — при новом заходе писать план заново от `balance-explained.md` и `parts/`.

## 7. Обновить notes/ после внедрения research (дрейф)

Что устареет в справочнике, когда планы из `notes/research/` реализуют. Править только после кода, сверяясь с ним.

- [ ] `notes/modes/01-gates-and-body.md` — статика Врат (дрен 0.9/20т, «~22 с», лимит `1+round(m·7)`) → экспонента, монотонные цели, `gateStrain`; `UNTIL_TAG`/grace-марки остаются, смысл тот же.
- [ ] `notes/modes/02-cloaks-and-tailed-beasts.md` — Хвостатый Haste I→II; Совершенный/Разделённый числа и upkeep → финал из `balance-explained.md`; allow-list плаща.
- [ ] `notes/modes/03-sage-and-six-paths.md` — Шесть Путей: upkeep, реген, ModePower +0.35→+0.20, тело +0.8/+2; Гудодама +6/+4 → +3/+3, орб/70т, −2 орба; Гудодама-форма стакается поверх (не исключение).
- [x] `notes/modes/04–07` (глаза) — upkeep-числа → растущий расход; Тенсейган: 9 орбов, Orb Shot 315 при m=1 (радиус 13.2), реген 75 т, кривая `0.28 / 0.0055`, tau 180 с, mastery floor 0.10 (рампа специально мягкая: ~10 минут на 1200 чакры к 95 %); DR ×0.75. Плоский upkeep 0.65 больше не используется.
- [ ] `notes/modes/08-mode-metrics.md` — все таблицы upkeep/DPS: flat → прогнозы `mode_forecast.py`; Врата 8: 132 DPS/кламп до 1 HP за ~21.1 с → safety 180 с; Гудодама 205.2 → ~110–140; Самехада `upkeep 50/реген 50` → «списание только за зачисленное» + `effectiveMax`.
- [ ] `notes/mode-comparison.md` — пересчитать тиры/DPS/EHP/`damagePerChakra` (формула привязана к flat-upkeep); метрики Врат, Самехады, ModePower.
- [ ] `notes/progression.md` — капы пула (diminishing, hard cap 500, медитация +200, falloff), восстановление после сна, бафф 30 с; книга-путеводитель вместо 6 страниц.
- [ ] `notes/skills.md` — числа дерева уже помечены устаревшими (+240): заменить на +830/+6.35 + diminishing; добавить флаги (`wither_sword_unlock`, майлстоуны) как условия покупки.
- [ ] `notes/techniques.md` — сбор сенина/расход Мудреца, OrbShot-урон, плащ Самехады (upkeep/добыча), батареи (Curios-слот, суммарный бар, `fuelUpkeep`), книга-путеводитель, новый тип урона `senjutsu`, требования Шести Путей.
- [ ] `notes/dojutsu.md` — числа глаз из финала; убрать «почти бесплатный upkeep» Бьякугана как проблему (решено: растущий расход покрывает).
- [ ] `notes/clones.md` — капы медитации, предложение «клоны собирают сенin» (только если примут; сейчас proposal).
- [ ] `notes/friends.md` — участие ≥15% (награда пати, не ласт-хит), Визер ≥33% для мечей, атрибуция клонов/снарядов владельцу.
- [ ] `notes/data-sync.md` — новые поля синка: `modeDrain*`, `modeStrainSeconds`, `gateStrainSeconds`, `batteryStored/Total`, `restedTimer`, `GuidebookData`, `wither_sword_unlock`.
- [ ] `notes/debug.md` — новые debug-команды: майлстоун игроку, strain/сон, батареи, книга.
- [ ] `notes/combos.md` — проверить наличие таблицы 12 групп глаз (Дхарма/Тенсейган); сейчас её нет — добавить из кода.
- [ ] `notes/secrets.md` — ModePower (+0.10…+0.35, кап +250 %, множитель до ×3.5) → финал (+0.20 Шесть Путей, авто-удары плащей исключены); числа Самехады; дубли про книгу.
- [ ] `notes/reuse.md` — добавить в индекс систем: `ModeHasteRules`, `ModeResourceCurve`, `GuidebookData`, `ProgressionRules`, `NarutoWorldFlags`→персональные майлстоуны.
- [ ] `notes/pitfalls.md` — новые грабли: `strain`/`gateStrain` session-only, сон только естественный, капы стака `ModeHasteRules`, флаг≠покупка.
- [ ] `notes/README.md` — добавить строки индекса: `mastery-plan.md`, `TODO.md`, `WEBChanges.md`, `temporary/`, `research/`.
- [ ] `notes/journal/` — после каждого внедрения: датированная запись (процесс из `notes/README.md`, не контент сюда).
