# 2026-11-24 — Сетка карточек в меню «Камуи: Шаг к другу»

## Что изменилось

* `client/gui/KamuiFriendsScreen` переписан: вместо списка кнопок только для активных друзей —
  фиксированная сетка 2 колонки × 3 ряда (6 слотов). Карточка 156×38, отступ 10; сетка
  центрируется по горизонтали и вертикали (`gridTop = max(52, (height - gridHeight) / 2)`).
* Пустые слоты рисуются всегда (тёмная заливка, серая рамка, по центру «Пусто»), поэтому сетка
  сохраняет симметрию, когда друзей меньше шести.
* Карточка — свой виджет `FriendCard extends AbstractWidget`: слева `PlayerFaceRenderer.draw`
  головой 24×24 с отступом 6, справа две строки — ник (белый) и местоположение (серый).
  Местоположение: дистанция в блоках, если друг в том же измерении, иначе название измерения
  (`minecraft:overworld` / `the_nether` / `the_end` переводятся, прочее — id без неймспейса).
  Офлайн-друг — «Не в сети», карточка неактивна.
* Заголовок опущен: его низ ровно на 24 px выше верхнего ряда, текст увеличен через `PoseStack`
  в 1.4 раза. Кнопка `gui.cancel` («Отмена») — по центру, на 22 px ниже нижнего ряда.
* Пагинация сохранена (стрелки слева/справа от сетки появляются только при >6 друзей, счётчик
  страниц — в зазоре под заголовком), чтобы не терять друзей из списка.
* Скин берётся из `ClientPacketListener#getPlayerInfo(uuid).getSkinLocation()`, фолбэк —
  `DefaultPlayerSkin.getDefaultSkin(uuid)`: это работает и для друга в другом измерении.

## Данные

`ClientboundKamuiFriendsPacket.Entry` теперь `(UUID id, String name, boolean online, String dimension, int distance)`.
Сервер (`KamuiJutsuAbility#openFriendMenu`) заполняет `dimension` из `online.level().dimension().location()`,
а `distance` (`-1` = «не измерить») считает только при совпадении уровня с кастером:
`round(sqrt(caster.distanceToSqr(online)))`. Кодирование — `writeUtf(..., 128)` + `writeVarInt`.

## Файлы

* `client/gui/KamuiFriendsScreen.java`, `network/s2c/ClientboundKamuiFriendsPacket.java`,
  `abilities/jutsus/KamuiJutsuAbility.java`.
* Lang: `naruto.gui.kamui.friends.{empty_slot,offline_short,distance,dim.overworld,dim.nether,dim.end}`
  в `en_us.json` и `ru_ru.json`.
* Заметки: `notes/friends.md` (описание меню).

## Проверка

`verify_all.py`: `check_lang`, `combos`, `assets` — PASS; `skill_tree` и `client_imports` — те же
унаследованные FAIL, что и до правки (файлы из отчёта не трогались). Отдельно прогнан `javac`
по трём изменённым файлам на класспуте `build/classpath/runClient_minecraftClasspath.txt` — без
ошибок. Игровой тест (вид сетки, головы, дистанции, межпространственный шаг) — за владельцем.

## Дополнение: страницы, сортировка, полировка

* **Пагинация.** `ITEMS_PER_PAGE = 6`, поля `currentPage` / `totalPages`; срез списка —
  `currentPage * 6 … currentPage * 6 + 6`, недостающие ячейки остаются «Пусто». При `totalPages > 1`
  под сеткой появляется ряд: `<` и `>` (20×20) по бокам кнопки «Отмена», под ним по центру
  «Страница N / M» (серый). `<` гаснет на первой странице, `>` — на последней.
  Колесо мыши тоже листает: `mouseScrolled` вызывает тот же `turn(±1)` и возвращает `true`, только
  если страница реально сменилась.
* **Сортировка.** В конструкторе список копируется и сортируется: онлайн первыми
  (`comparing(Entry::online).reversed()`), внутри групп — по имени без учёта регистра. Серверная
  сортировка осталась, клиентская страхует от старого/иного порядка.
* **Карточка.** Текстовый блок центрируется по высоте головы: `blockHeight = lineHeight * 2 + 2`,
  `nameY = y + (38 - blockHeight) / 2`, вторая строка через `lineHeight + 2` (зазор 2 px).
  Ник офлайн-друга — серый `0xFFAAAAAA`, поверх головы дополнительно полупрозрачная чёрная
  заливка `0x66000000`. Рамка обычной карточки — тёмно-серая `0xFF3A3A3A`, при наведении на
  онлайн-друга — красная `0xFFD9524E` с затемнённо-красным фоном.
* **Крестик.** Новый подписчик `client/gui/KamuiMenuOverlayEvents`: `RenderGuiOverlayEvent.Pre`
  отменяет `VanillaGuiOverlay.CROSSHAIR`, пока открыт `KamuiFriendsScreen`.
* Lang: `naruto.gui.kamui.friends.page` теперь `«Страница %s / %s»` / `"Page %s / %s"`.
