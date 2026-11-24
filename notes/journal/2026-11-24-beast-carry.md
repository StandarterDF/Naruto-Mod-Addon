# Переноска зверя: NBT-перенос как в Carry On (24.11.2026)

Раньше техника только запоминала UUID существа и каждый тик телепортировала его над головой.
Существо оставалось в мире: тикало, сохраняло ИИ, получало урон, дёргалось из-за интерполяции и
терялось при смене измерения. Замедления носителя не было, лиза `carry_until` не читалась.

Теперь сделано по образцу мода Carry On (ветка 1.20, `PickupHandler`/`PlacementHandler`):

* `BeastCarryAbility#capture` сохраняет полный NBT (`saveWithoutId` + `id`), чистит позицию,
  движение, огонь, пассажиров и `discard()`-ит сущность. NBT лежит в
  `player.getPersistentData()`: `narutomod:carried_beast` (CompoundTag), `..._name`, `..._weight`,
  плюс общая лиза `narutomod:carry_until`. Старый UUID-ключ `narutomod:carried_entity` удаляется.
* `release` восстанавливает сущность через `EntityType.create`, ставит её в первую свободную точку
  перед носителем (`level.noCollision`), возвращает имя/здоровье/инвентарь/торговлю.
* `BeastCarryEvents` — тик (замедление и страховка по лисе), смерть (зверь ставится на землю,
  стойка снимается), `Clone`, `StartTracking`, логин, смена измерения.
* `network/BeastCarryBroadcast` + `ClientboundBeastCarryPacket` + `client/ClientBeastCarry` +
  `client/renderer/BeastCarryRenderEvents`: сервер рассылает NBT всем, кто видит носителя, клиент
  собирает stand-in и рисует его **в руках перед грудью** (масштаб от габаритов, третий вид —
  `RenderPlayerEvent.Post`). Руки сгибает `mixin/client/CarryArmsMixin` на `PlayerModel.setupAnim`.
  В первом лице копия рисуется **точно как в Carry On** (`RenderHandEvent`, тот же трансформ:
  scale 0.8, поворот на 180°, смещение `(0, -height-0.1, width+0.1)`); событие руки отменяется,
  чтобы пустая рука не рисовалась сквозь зверя. Голова копии держится прямо по корпусу, а не за
  мышью — иначе модель дёргается, и старые `xOld/yOld/zOld` приравниваются к текущим, чтобы рендер
  не интерполировал от устаревшей позиции.
* `TechniqueMarkEvents.carryBody` удалён; атака по-прежнему блокируется через
  `BeastCarryAbility.isCarrying`.

Ограничения: не игрок/клон, не `MONSTER`/`Enemy`, ширина ≤ 1.5, высота ≤ 2.2, HP < 100, чужой
приручённый питомец — отказ. Вес = `0.6 * w * h + 0.02 * maxHP` (0.15–2.0); цена
`0.15 * (1 + weight)` за тик с обычной скидкой освоения; замедление
`min(0.42, 0.10 + 0.20 * weight) * (1 - 0.35 * mastery)`.

Грабли на будущее:

* `RenderPlayerEvent.Post` не срабатывает, если `Pre` отменён — при активной Хенге в виде моба
  копия зверя рисуется вручную из `HengeRenderEvents.renderAsMob`; в виде чужого игрока вложенный
  рендер сам присылает `Post`. Если появятся другие мод-рендеры, отменяющие `Pre`, им нужен такой же
  вызов `BeastCarryRenderEvents.renderCarried`.
* NBT тела переживает перелоги и измерения; лиза обновляется в `performServer`, а на логине — только
  если стойка всё ещё активна (`ToggleState.isActive`). Иначе `BeastCarryEvents.onLoggedIn` сразу
  опускает зверя, чтобы он не завис в сохранении навсегда.
* `player.getPersistentData()` копируется при респавне (`ServerPlayer#restoreFrom`), поэтому смерть
  обязана очищать тег до клонирования — иначе зверь размножится. Это делает `LivingDeathEvent`, а
  `PlayerEvent.Clone` оставлен страховкой.
