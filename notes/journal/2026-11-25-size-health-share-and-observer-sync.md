# 2026-11-25 — Доля здоровья размера и синк масштаба всем наблюдателям

## Механика

* **Доля HP больше не «залипает» на моменте смены размера.** `EntitySize.HEALTH_SHARE_KEY` теперь
  пишется не только в `EntitySize#set`, но и на logout (`SizeEvents#onPlayerLoggedOut`,
  priority `LOWEST`, уже после `MindTransferManager#abort`), и раз в 40 тиков, пока тело увеличено
  (кроме вселения в чужое тело — там максимум принадлежит морфу). На login доля читается только для
  неродного размера: файл всё равно читает HP по обычному максимуму 20, и без этого выросшее тело
  входило бы с 20/100. Раньше на login перезаписывалось **фактически загруженное** HP старым
  значением — урон или лечение перед перезаходом отменялись. Теперь перезаход не лечит и не калечит.
* **`PlayerEvent.Clone`** копирует и `size`, и `health_share` вручную (ForgeData сам не переносится,
  только `PlayerPersisted`). На смерти тело сохраняет размер и получает полную полосу нового
  максимума; при возврате из Энда (клон без смерти) полоса восстанавливается по доле. Синк размера
  вынесен в **`PlayerEvent.PlayerRespawnEvent`**: `Clone` срабатывает до `ServerPlayer#setId` и до
  респавн-пакета, поэтому пакет оттуда уходил бы с чужим (временным) entity id.
* **Масштаб тела синкается всем наблюдателям.** `ClientboundSizePacket` получил entity id:
  `ClientboundSizePacket(entityId, scale)`. Сервер шлёт одно **комбинированное** число
  (циферблат × рост тела моба) через `EntitySize#sync` в `TRACKING_ENTITY_AND_SELF` при смене
  размера, на login, на смену измерения и на респавн, и повторно в `PlayerEvent.StartTracking`
  (`EntitySize#sendScale`). `MindTransferManager` больше не шлёт combined-пакет только себе — старт и
  конец вселения идут через `EntitySize#sync`.
* **Клиент хранит по entity id**: `ClientSizeData` — `Map<Integer, Float>`, `get(int)`; старый
  `get()` остался для локального игрока (камера). Пакет сам зовёт `refreshDimensions()` для затронутой
  сущности, поэтому чужой хитбокс/высота глаз обновляются сразу. Кэш чистится на logout и на смене
  измерения (entity id другого уровня); respawn в том же измерении id сохраняет.
* **Применение у всех игроков**: `PlayerDimensionsMixin` использует `MorphScale.combined` (сервер:
  размер × морф; клиент: уже комбинированное число из пакета), `PlayerRendererScaleMixin` больше не
  фильтрует по `Minecraft#player` и масштабирует модель любого игрока. `MorphScale.of` на клиенте
  остаётся 1 — второго слагаемого в пакете нет.
* `ClientMorphData` получил такую же очистку по измерению/logout, чтобы морф-вид не переезжал на
  чужие entity id.

## Файлы

* Правки: `capabilities/size/EntitySize`, `events/SizeEvents`, `network/s2c/ClientboundSizePacket`,
  `client/ClientSizeData`, `client/ClientSizeScrollHandler` (убраны локальные logout/clone-хуки —
  они переехали в `ClientSizeData`), `mixin/common/PlayerDimensionsMixin`,
  `mixin/client/PlayerRendererScaleMixin`, `util/MorphScale`, `client/ClientMorphData`,
  `abilities/mindtransfer/MindTransferManager`.
* `PacketHandler` и регистрация пакета не менялись — изменился только payload.
* Заметки: `notes/dojutsu.md` (раздел `size_shift`, список файлов, грабли),
  `notes/techniques.md` (пакет масштаба и морф).

## Проверка

`verify_all.py`: `check_lang`, `combos`, `assets` — PASS. `skill_tree` и `client_imports` — те же
унаследованные FAIL, что и до правки (дерево не трогали; в `client_imports` только старые
`PlayerAnimHandler`, `EntitySize`, `NarutoConfig`, `NarutoArmorItem`). Новых клиентских импортов вне
`client/` нет. Сборка и игровая проверка — за владельцем: (1) урон/лечение перед релогом на
увеличенном размере не откатываются; (2) второй игрок видит рост, хитбокс и высоту глаз первого;
(3) старт/конец вселения и `StartTracking` сохраняют комбинированный масштаб у наблюдателей.
