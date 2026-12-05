# ERRORs — найденные дефекты

Аудит от 27.11.2026: коммиты за 24–27.11 и задачи Kanban, стоявшие в работе.
Записываются только подтверждённые по коду дефекты и расхождения; решения по балансу сюда не
попадают (для них — отдельный раздел в конце).

Статусы:

- **OPEN** — воспроизводится по коду, исправление не сделано;
- **DECIDE** — нужно решение владельца, прежде чем менять поведение;
- **FIXED** — закрыто, оставлено для истории.

---

## E-001. «Водяная рука» и «Огненный кулак»: грейс метки не работает ни одного тика

**Статус:** OPEN · **Важность:** средняя · **Область:** тайдзюцу, стойки

**Где:**

- `src/main/java/com/sekwah/narutoaddon/abilities/jutsus/WaterHandAbility.java:66-70, 119, 203-209`
- `src/main/java/com/sekwah/narutoaddon/abilities/jutsus/FlameFistAbility.java:49-53, 86, 120-124`

**Что происходит.** Обе стойки в `performServer` пишут в persistent data метку
`narutomod:water_hand_until` / `narutomod:flame_fist_until` со значением `gameTime + MARK_GRACE`
(5 тиков). Комментарий обещает, что удар, разрешившийся через мгновение после ручного выключения,
ещё получит толчок (вода) или поджог (огонь). Но `handleAbilityEnded` сразу удаляет эту метку, а
`isUp(player)` — единственная проверка в melee-хуке — читает именно её. Поэтому грейс не живёт ни
одного тика: после выключения стойки удар уже ничего не делает.

**Как проверить.** Включить стойку, выключить её и ударить в следующие 1–4 тика. Ожидаемо по
комментарию — толчок/поджог; фактически — ничего.

**Варианты исправления.**

1. Убрать `MARK_GRACE` и обещание из комментария: метка нужна только на текущий тик.
2. Либо не удалять метку в `handleAbilityEnded`, дать ей истечь естественным образом. Тогда
   `handleCost` должен определять «открытие» по `ToggleState.isActive(...)`, а не по `isUp(...)`,
   иначе повторное включение в течение 5 тиков будет считаться удержанием и спишет только upkeep.

Второй вариант даёт заявленное поведение, но требует аккуратной проверки повторного включения.

---

## E-002. Стойки воды и огня задевают союзников: нет проверки `Friends.isOwnSide`

**Статус:** OPEN · **Важность:** средняя · **Область:** тайдзюцу, союзники

**Где:**

- `src/main/java/com/sekwah/narutoaddon/abilities/jutsus/WaterHandAbility.java:146-157` — `onMeleeHit`
- `src/main/java/com/sekwah/narutoaddon/abilities/jutsus/FlameFistAbility.java:95-98` — `onMeleeHit`
- вызов: `src/main/java/com/sekwah/narutoaddon/events/KenjutsuStanceEvents.java:69-78`

**Что происходит.** `KenjutsuStanceEvents#onLivingHurt` вызывает `onMeleeHit` для любой цели, кроме
самого кастера. Внутри `onMeleeHit` нет проверки `Friends.isOwnSide(caster, victim)`:

- вода толкает цель на `0.6` и тушит её;
- огонь поджигает цель на 3 секунды.

При этом соседняя ветка «+25 % по мобам Нижнего мира» проверку союзников делает
(`!Friends.isOwnSide(caster, victim)`), а ответный поджиг в `onCasterHurt` — тоже. То есть фильтр
задуман, но в сам удар не попал.

**Кого это касается.** Игроков-друзей прикрывает `FriendEvents#onLivingHurt` (priority `HIGH`,
отменяет событие до обычного обработчика), поэтому зарегистрированный друг урон не получает. А вот
**свои приручённые питомцы** (`TamableAnimal#isAlliedTo` считает их союзными владельцу) и
**товарищи по scoreboard-команде** под эту отмену не попадают: их толкнёт водой или подожжёт огнём
собственная стойка кастера.

**Как проверить.** Включить «Водяную руку» или «Огненный кулак» и ударить своего волка/кошку или
тиммейта (при включённом PvP/уроне по своим). Питомец отлетает от воды и загорается от огня.

**Предлагаемое исправление.** В начале обоих `onMeleeHit`:

```java
if (Friends.isOwnSide(caster, victim)) {
    return;
}
```

Либо одна проверка в `KenjutsuStanceEvents` перед вызовом пары (но тогда её придётся держать в
одном месте для обеих стоек — лучше внутри `onMeleeHit`, чтобы прямой вызов из другого места тоже
был безопасным).

---

## E-003. Загрузка пресета не сбрасывает остаточное напряжение режимов и врат

**Статус:** DECIDE · **Важность:** низкая · **Область:** `/naruto debug preset load`

**Где:** `src/main/java/com/sekwah/narutoaddon/commands/PresetStore.java:152-229`

**Что происходит.** Пресет задуман как «готовое тело»: `SkillData` и `MasteryData` сбрасываются и
восстанавливаются из файла, стойки выключаются, пулы заполняются до максимума. Но session-only
усталость не трогается:

- `modeStrain` и `modeStrainBaseline` (остаточное напряжение каждой стойки);
- `commonStrainSeconds` (общая усталость);
- `gateStrain` (послесвечение Врат).

Если загрузить пресет сразу после долгой игры или теста Шести Путей, первый же включённый режим
будет стоить дороже, чем у «свежего» персонажа: `ModeResourceCurve.currentDrainPerSecond` получает
старое `strainSeconds`. Для отладочного инструмента это неожиданно — пресет обещает одинаковый
старт в любом мире.

**Как проверить.** Подержать Шесть Путей/Шаринган, выйти, загрузить пресет и сразу включить тот же
режим. Сравнить расход и прогноз с персонажем, который только что зашёл в мир.

Оговорка: журнал `2026-11-27-debug-presets.md` прямо говорит, что «временные состояния мира не
сохраняются и не заменяются». Если усталость считается таким состоянием, это не дефект, а
решение; тогда `clearModeStrain` вызывать не нужно. Но строка «загруженный персонаж готов к
тесту» и одинаковый старт в любом мире с этим расходятся — поэтому вопрос вынесен в DECIDE.
Счётчик Врат (`gateCount`) тоже не сбрасывается: загрузка пресета при открытых Вратах оставит
игрока в них.

**Предлагаемое исправление.** В `PresetStore.apply` после сброса прогресса и до заполнения пулов:

```java
data.clearModeStrain();
data.clearCommonStrain();
data.clearGateStrain();
```

Методы уже есть в `INinjaData` (`clearModeStrain`, `clearGateStrain`, `clearCommonStrain`).

---

## E-004. Битый или пустой файл пресета даёт NPE вместо сообщения об ошибке

**Статус:** OPEN · **Важность:** низкая · **Область:** `/naruto debug preset` (только оператор)

**Где:**

- `src/main/java/com/sekwah/narutoaddon/commands/PresetStore.java:144-146` — `read`
- `src/main/java/com/sekwah/narutoaddon/commands/PresetStore.java:152-156` — `apply`
- `src/main/java/com/sekwah/narutoaddon/commands/NarutoDebugCommand.java:584-585` — `load` ловит только `IOException`
- `src/main/java/com/sekwah/narutoaddon/commands/NarutoDebugCommand.java:619-627` — `list` читает каждый файл и сразу зовёт `tag.getList`

**Что происходит.** `NbtIo.readCompressed(File)` может вернуть `null`, если корневой тег файла имеет
тип `0` (пустой/обрезанный NBT, а не битый gzip). `PresetStore.read` возвращает это значение как
есть, а `apply` сразу вызывает `tag.getInt(VERSION)` → `NullPointerException`. Команда ловит только
`IOException`, поэтому игрок увидит не «пресет повреждён», а исключение команды в логе.

Дополнительно `PresetStore.exists` проверяет только наличие файла, а не то, что это читаемый пресет.

**Как проверить.** Создать `config/narutoaddon/presets/broken.nbt` с одним байтом `0x00` и выполнить
`/naruto debug preset load broken` или `/naruto debug preset list`.

**Предлагаемое исправление.**

```java
CompoundTag tag = read(name);
if (tag == null) {
    throw new IOException("Empty preset: " + name);
}
```

Можно добавить такую же проверку в `read`, чтобы все вызовы были защищены одинаково.

---

## E-005. Открытие «Совершенного плаща» снимает «Разделённый плащ», хотя ModeBus считает их парой

**Статус:** OPEN · **Важность:** средняя · **Область:** плащи, `CloakEntry`

**Где:**

- `src/main/java/com/sekwah/narutoaddon/util/CloakEntry.java:220-229` — `keeps(...)`
- `src/main/java/com/sekwah/narutoaddon/abilities/ModeBus.java:67-73` — `PREREQUISITES`
- `src/main/java/com/sekwah/narutoaddon/abilities/jutsus/PerfectCloakAbility.java:154-160` — вызов `CloakEntry.opened(STAGE_PERFECT)`

**Что происходит.** `ModeBus.PREREQUISITES` объявляет `divided_cloak ↔ perfect_cloak` взаимной парой:
«Either may be opened first, and neither closes the other». `ModeBus.closeOthers(perfect)` эту пару
соблюдает и `divided_cloak` не закрывает. Но через тик `CloakEntry.enforce` вызывает
`closeModes(..., STAGE_PERFECT)`, а `keeps(STAGE_PERFECT, ...)` возвращает `true` **только** для
`PerfectCloakAbility.ID`. `DividedCloakAbility.ID` входит в `MODES`, поэтому его стойка
выключается — вместе с баффами союзников, которые тот раздавал.

**Как проверить.** Включить «Разделённый плащ», затем «Совершенный плащ». На следующем тике
«Разделённый» исчезает из HUD и из toggle-набора. Обратное открытие
(`ModeBus.closeOthers(divided)`) «Совершенный» сохраняет, так что пара работает только в одну
сторону.

**Предлагаемое исправление.**

```java
if (stage == STAGE_PERFECT) {
    return matches(id, PerfectCloakAbility.ID) || matches(id, DividedCloakAbility.ID);
}
```

(импорт `DividedCloakAbility` в `CloakEntry` уже есть — класс используется в `CHAKRA_CLOAKS`).

---

## E-006. «Сукунахикона» гасит снаряд, попавший в стену или моба рядом с носителем глаза

**Статус:** OPEN · **Важность:** средняя · **Область:** Дхарма, пассивка `mechanic:sukunahikona_aura`

**Где:** `src/main/java/com/sekwah/narutoaddon/events/SukunahikonaEvents.java:28-72`

**Что происходит.** Обработчик `ProjectileImpactEvent` не смотрит на `event.getRayTraceResult()`:
он ищет любого игрока с открытым глазом и узлом в радиусе 8 блоков от снаряда и при совпадении
делает `event.setCanceled(true); projectile.discard()`. `ProjectileImpactEvent` приходит и на
попадание в **блок**, и на попадание в **моба**. Поэтому стрела, воткнувшаяся в стену или в
корову рядом с носителем Дхармы, просто исчезает — хотя в него самого она не летела.

**Как проверить.** Открыть Дхарму с купленным узлом, встать в 5–7 блоках от стены и выстрелить в
стену (или дать скелету выстрелить в моба рядом). Снаряд исчезает, не оставив стрелы.

**Предлагаемое исправление.** Реагировать только на попадание в самого носителя:

```java
if (!(event.getRayTraceResult() instanceof EntityHitResult hit)
        || hit.getEntity() != player) {
    continue;
}
```

Если нужна защита «снаряд летит в игрока, но ещё не попал», то проверять вектор движения
снаряда к игроку, а не просто близость; попадания в блоки и третьих лиц не трогать.

---

## E-007. «Сферы Истины» Тенсейгана снижают урон от снарядов и взрывов, а не только от ударов телом

**Статус:** DECIDE · **Важность:** средняя · **Область:** Тенсейган, `mechanic:truth_orbs`

**Где:** `src/main/java/com/sekwah/narutoaddon/events/TruthOrbEvents.java:36-63`

**Что происходит.** После бафа 27.11 пассивка режет **любой** `LivingHurtEvent`, у которого есть
сущность-источник, на `×0.5`. Ветка `attacker = getSource().getEntity()` для стрелы — это
**стрелок**, для фаербола — метатель, для TNT/падающего блока — сама сущность. В журнале
`2026-11-27-canon-tenseigan-dharma.md` правило описано как «любой удар от тела», то есть ближний
бой; фактически пассивка работает и по снарядам, и по взрывам, и по TNT, причём без проверки
`event.isCanceled()`.

**Как проверить.** Открыть Тенсейган с купленным узлом и получить попадание стрелы или взрыв
крипера: урон вдвое меньше, хотя это не «удар от тела».

**Если правило действительно только про тело:**

```java
if (!(event.getSource().getDirectEntity() instanceof LivingEntity attacker)
        || attacker == target) {
    return;
}
```

**Если задумано шире** (любой источник с сущностью), нужно поправить формулировку в журнале и
таблице режимов, чтобы баланс и описание не расходились.

---

## E-008. Отходняк Врат больше нигде не читается, хотя notes обещают его в `/naruto debug state`

**Статус:** OPEN · **Важность:** низкая · **Область:** HUD Врат, debug-команда, документация

**Где:**

- `src/main/java/com/sekwah/narutoaddon/client/GateCounterOverlay.java` — теперь отдаёт только ранг
- `src/main/java/com/sekwah/narutoaddon/client/ModeHudOverlay.java:176-182` — показывает `modeStrain` и `restedTimer`, но не `gateStrainSeconds`
- `src/main/java/com/sekwah/narutoaddon/commands/NarutoDebugCommand.java:370-396` — `dumpState` не печатает ни `gateStrain`, ни `commonStrain`, ни `getPeakModeStrainSeconds`
- `notes/WEBChanges.md:203-207` — «`gateStrainSeconds` остаётся синхронизированным состоянием и виден в `/naruto debug state`»

**Что происходит.** Строки `naruto.gui.gates.strain`/`.rest` удалены намеренно (один владелец
левого верхнего угла, ранг Врат — единственная строка). Но значение `gateStrainSeconds` осталось
синхронизированным и влияет на следующий вход во Врата (`EightGatesAbility` берёт
`getGateEntryStrainSeconds()`), а посмотреть его негде: `dumpState` его не выводит, вопреки
записи в `WEBChanges`. Игрок после закрытия Врат не видит, сколько «отходняка» ещё осталось.

**Как проверить.** Открыть и закрыть Врата, затем `/naruto debug state` — строки про strain нет;
HUD показывает только ранг и общий `mode.rest`.

**Предлагаемое исправление.** Либо добавить в `dumpState` строку вида
`strain: gate=… common=… modePeak=…`, либо исправить `WEBChanges` и считать, что число доступно
только через отладку в коде. Первый вариант полезнее: значение уже синхронизировано.

---

## E-009. Свиток Шести Путей не пишет в подсказке, что нужен Риннеган или Тенсейган

**Статус:** OPEN · **Важность:** низкая · **Область:** предметы, подсказки

**Где:**

- `src/main/java/com/sekwah/narutoaddon/item/NarutoItems.java:339` — `createScroll("six_paths_mode", null)`
- `src/main/java/com/sekwah/narutoaddon/item/JutsuScrollItem.java:206-216` — `appendHoverText`

**Что происходит.** У свитка Шести Путей `base == null`, поэтому общая строка
`naruto.scroll.requires_base` не добавляется. Требование «Риннеган **или** Тенсейган» проверяется
только в `use` (сообщение `naruto.scroll.base_required.six_paths_eye`). Игрок видит «Teaches Six
Paths Mode» и общий hint, но не знает, почему свиток не читается, пока не попробует.

**Как проверить.** Навести курсор на `scroll_six_paths_mode` без выученного глаза — в подсказке нет
ни слова о глазе.

**Предлагаемое исправление.** В `appendHoverText` добавить ветку:

```java
if ("six_paths_mode".equals(this.knowledge.getPath())) {
    tooltip.add(Component.translatable("naruto.scroll.requires_base.six_paths_eye")
            .withStyle(ChatFormatting.DARK_RED));
} else if (this.base != null) { ... }
```

Ключ уже есть в `en_us`/`ru_ru`.

---

## E-010. Свитки Хвостатого и Совершенного плаща остались предметами, но больше ничего не открывают

**Статус:** OPEN · **Важность:** низкая · **Область:** предметы, дерево скилов

**Где:**

- `src/main/java/com/sekwah/narutoaddon/skills/Skill.java:79-103` — `SCROLL_GATED`
- `src/main/java/com/sekwah/narutoaddon/item/NarutoItems.java:344-345` — `SCROLL_PERFECT_CLOAK`, `SCROLL_TAILED_CLOAK`
- `src/main/java/com/sekwah/narutoaddon/item/NarutoCreativeTabs.java:138-140` — оба свитка в креативной вкладке

**Что происходит.** В `2a12d72` из `SCROLL_GATED` убрали `ability:perfect_cloak` и
`ability:tailed_cloak`, потому что их свитки не падают в луте, а узлы гейтятся боссами (Визер /
Варден). Узлы теперь покупаются по боссовым майлстоунам без свитка, но сами предметы
`scroll_perfect_cloak` и `scroll_tailed_cloak` остались зарегистрированными и лежат в креативной
вкладке. Прочитать их можно (проверки базы и `firstMissingBase` пройдут, если плащ-база выучена),
но знание свитка уже ничего не открывает: `requiresScroll` для этих узлов false, а
`AbilityUnlocks.isUnlocked0` свиток не проверяет. Игрок получает предмет с подсказкой «teaches»,
который не даёт ни техники, ни скидки.

**Как проверить.** Выдать себе `scroll_perfect_cloak` (или `scroll_tailed_cloak`), прочитать при
выученной базе, затем проверить узел/технику. Знание запишется, но узел всё равно требует
боссовый майлстоун, а без узла техника не работает.

**Предлагаемое исправление.** Одно из двух:

1. убрать оба свитка из регистрации, креативной вкладки и любых торговых/лутовых списков; либо
2. оставить их как «знание» и вернуть узлы в `SCROLL_GATED`, но тогда свиток должен реально
   падать (сейчас его нет ни в одном loot-файле), иначе узел снова станет недоступным.

Первый вариант соответствует журналу `2026-11-26-plan-implementation-review.md` («boss-rewarded
techniques use milestone flags and are deliberately absent from scroll gates»).

---

## Проверено, дефектов не найдено

| Что | Результат |
|---|---|
| #493, `build.gradle:386-392` | `getReleaseChangelog()` корректно возвращает `''` без `CHANGELOG.md`; при наличии файла результат прежний. Дев-клиент владельца запускается. |
| #444, `SuggestionAbility` + `SuggestedTradeMixin` | Метки `suggested_price_until/owner` пишутся на торговца; скидка применяется в конструкторе `MerchantMenu`, снимается в `removed`; `HERO_OF_THE_VILLAGE` в коде отсутствует; миксин зарегистрирован. |
| #425, «Переселение разума» | Старый путь `taken()`/`MOB_TAG`/`getUUID` удалён вместе с переписыванием на `MindTransferManager`; NPE-места нет. |
| #258, уклонение Сенригана | `ProjectileImpactEvent` отменяется, снаряд проталкивается за хитбокс, взрывы гасятся в `onExplosionDetonate`, ближний бой режется вдвое, стойка требует открытый Сенриган. |
| #218, резолвер `Ability.ID` | `NarutoAbilities.byId(ResourceLocation)` покрывает оба namespace и используется во всех resource-id путях; оставшиеся `ABILITIES.getValue` — числовой by-id в базовых миксинах и проверка addon-ключа в `NinjaData.toAddonAbilityId`. |
| #397, общая сетка комбо | `ComboGroup` содержит группы `3112/3113/3121/3321`; пары `133`/`211` — групповые базы (`ComboLayout.validate` учитывает их отдельно), коллизий нет. |
| Коммиты 24–27.11: guidebook, pulses, presets, Senrigan overlays, Six Paths either eye, Beast Carry, water walk, water/flame pairs, Tenseigan/Dharma | Прочитаны журналы и код; дефектов, кроме E-001…E-010, не найдено. |
| `6d2adda`, Beast Carry «в руках» | `capture`/`release`/`place`, бродкаст и рендер проверены по коду; NBT-путь не теряет здоровье/инвентарь, смерть и смена измерения освобождают тело. |
| `ff0712a`, тултип дерева скилов | `baseId` строится только из `ability:<path>`, `mechanic:`/чужого namespace в `baseRequirements` нет — `ResourceLocation` не бросит исключение. |

## Открытые хвосты (не дефекты кода)

- **#217 «Доперенос»** остаётся в `In Progress`, но опора задачи отсутствует: `tmp/content_gap.ps1`
  и `tmp/port_content_gap.md` в репозитории нет, а эталон — сборка форка 1.11.0, код которой по
  правилам проекта нельзя копировать. Задачу стоит переписать под текущую базу 1.8.1 или закрыть.
- **#425, #258, #397** переведены в `Implemented`; за владельцем остаются игровые сценарии
  (снаряд сквозь игрока, смерть цели посреди вселения, все шесть веток комбо).

## Решения, которые не являются ошибками

- **Первый тик стоек воды/огня стоит `15.1`.** `handleCost` на открытии берёт `OPEN_COST + UPKEEP`
  (`15.0 + 0.1`). Это зафиксировано в журнале `2026-11-27-water-hand-audit.md` как вопрос владельцу:
  оставить или начинать upkeep со следующего тика.
- **`clearFire()` в водяной стойке универсален.** Код тушит любой огонь на носителе, lang теперь
  описывает это без сужения «только свой огонь». Расхождения текста и кода больше нет.
- **Плащи не дают `clearFire`/огнестойкости.** Асимметрия с водяной стойкой намеренная (журнал
  `2026-11-27-water-flame-stances.md`), пока не решено иначе.
