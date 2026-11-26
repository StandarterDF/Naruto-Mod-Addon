# 2026-11-24 — Сенриган: ромбики, фокус и ванильный контур

## Концепция

* `SenriganThreatOverlay` переписан с «кольцо + плашка над каждым» на двухрежимную схему.
* **Пассивно:** у каждого тела в пузыре глаза (35 блоков) в центре тела сквозь стены рисуется
  маленький аддитивный ромбик (`QUADS`, `POSITION_COLOR`, `SRC_ALPHA/ONE`), цвет — розово-красный
  у `Enemy`, бирюзовый у мирных. Ромбик слегка дышит и растёт с дистанцией, чтобы не исчезать в
  пиксель вдали.
* **Имена:** под ромбиком `Font.drawInBatch(..., SEE_THROUGH)` полупрозрачным белым. Имя пишется
  только если у моба меньше двух соседей в радиусе 3.5 блока (`neighboursOf`); в толпе остаётся
  только ромбик, иначе десяток имён сливается в нечитаемую стену.
* **Фокус:** среди всех тел выбирается одно с максимальным `dot` (направление камеры на центр
  тела), порог `0.965`. Оно хранится в статическом `focusedEntity`; при выключении глаза, уходе
  цели из радиуса или взгляде в сторону сбрасывается в `null` в том же кадре.
  У фокусного моба ромбик не рисуется, вместо него — существующая компактная плашка ХП и
  сролленного лута над головой (глубина выключена, иконки идут через see-through двойники
  `RenderType`, см. ниже).
* **Контур:** `mixin/client/SenriganFocusGlowMixin` инжектит в
  `Minecraft#shouldEntityAppearGlowing` и возвращает `true` для `SenriganThreatOverlay.isFocused`.
  Это ванильный glowing-пайплайн (`entity_outline` post chain), то есть тот же контур, что даёт
  спектральная стрела; серверу ничего не отправляется. Один кадр задержки: фокус считается в
  `AFTER_WEATHER`, а контур рисуется в entity-пасе раньше в том же кадре.

## Пайплайн

* Всё в `RenderLevelStageEvent § AFTER_WEATHER`, modelview временно в identity, view-матрица из
  `event.getPoseStack()`, вершины — `world - camera`, как в ванильном entity-пасе.
* Позиция тела интерполируется `entity.getPosition(partial)`, центр = позиция + `bbHeight/2`.
* Порядок: ромбики (аддитивно, сразу) → имена (очередь + `endBatch` с выключенной глубиной) →
  плашка фокуса (подложка сразу, текст/иконки в очередь + `endBatch`).
* В `finally`: `lineWidth(1)`, `setShaderColor(1,1,1,1)`, `defaultBlendFunc`, `disableBlend`,
  `enableDepthTest`, `depthMask(true)`, `enableCull`, возврат modelview-стека.

## Грабли, которые остались важными

* `RenderType` включает depth-состояние сам при flush, поэтому `disableDepthTest()` вокруг
  `endBatch()` иконки за стеной не спасает: `Sheets.*` ставят LEQUAL. `seeThrough(RenderType)`
  кэширует (`IdentityHashMap`) двойника с тем же `format()`/`mode()` и атласом, но с
  `DepthTestStateShard("always", GL_ALWAYS)` (setup/cleanup не трогают GL) и `OUTPUT` в main target.
  Шейдер по формату: `NEW_ENTITY` → entity translucent, `BLOCK` → block translucent; glint-слои —
  glint-шейдер и `ENCHANTED_GLINT_ENTITY`.
* Радиус 35 намеренно шире серверного ролла (32): на 33–35 блоках ромбик и имя есть, а лут-строка
  плашки может быть пустой.

## Файлы

* Правки: `client/SenriganThreatOverlay` (переписан), `resources/mixins.narutoaddon.json`
  (добавлен `client.SenriganFocusGlowMixin`).
* Новые: `mixin/client/SenriganFocusGlowMixin`.
* `client/ClientThreatDrops` не тронут — плашка читает тот же кэш.

## Проверка

* В игре не проверено. Владельцу: толпа 10+ мобов (только ромбики, без имён), одиночные мобы
  (ромбик + имя), наведение на моба сквозь стену (ромбик исчез, контур и плашка с лутом), отвод
  взгляда/выключение глаза (контур снят), Oculus вкл/выкл, F1.
* `verify_all.py`: `check_lang`, `combos`, `assets` — PASS; `skill_tree` и `client_imports` падают
  на унаследованных файлах (`NarutoConfig`, `EntitySize`, `NarutoArmorItem`, `PlayerAnimHandler`).
* Сборка — за владельцем.
