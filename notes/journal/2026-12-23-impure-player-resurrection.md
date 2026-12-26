# Нечистое воскрешение: захват игроков и воскрешённый двойник (23.12.2026)

* Захват игрока работает в том же окне захвата `ImpureResurrection`, что и мобы: в
  `ImpureResurrectionEvents#onLivingDrops` ветка `Player` идёт **до** `isEligibleCapture` и
  `isSummon`; при убийстве другим игроком/его клоном/техникой (кредит через `creditedOwner`) в
  `event.getDrops()` добавляется `captured_mob_scroll` с `PlayerData`, без `getDrops().clear()` —
  ванильный дроп игрока и `keepInventory` не затрагиваются. Самоубийство и creative/spectator
  запрещены. `ShadowCloneEvents#onLivingDrops` больше не собирает дропы игрока и слуг в мешок
  клона.
* Данные свитка игрока (`PlayerData`): `UUID`, `Name`, `SkinTextures` (base64 property),
  `NinjaData` (полный `INinjaData#serializeSyncNBT`), `Equipment` (6 слотов), `Ammo`/`Kunai`
  (копия лука/куная жертвы, не кастера). Шаблон свитка остаётся `CapturedMobScrollItem`:
  `isPlayerScroll`, tooltip «Игрок: …», реген здоровья в инвентаре работает как у мобов.
* Новая сущность `ImpurePlayerEntity extends ShadowCloneEntity` + `EntityType impure_player`
  (`NarutoEntities`), свои synced-поля персоны (UUID/имя/текстура скина), рендер через
  `ShadowCloneRenderer` (скин/slim по персоне, имя без countdown; на клиенте — `PlayerInfo` или
  `SkinManager` по сохранённому `textures`). Владелец (`getOwner()`) остаётся кастером, чтобы
  работали follow/defend AI, друзья, upkeep, маркер и кредит убийства; личность жертвы отдельно.
* Снимок способностей: `CloneModes#dataOf` возвращает `ImpurePlayerEntity#getSnapshotData()`
  (автономный `NinjaData`), поэтому Clone*Art'ы читают дерево/освоение/режимы убитого, а не
  кастера. `loadSnapshot` чистит сессионное состояние (кулдауны, supply chest, маркеры, henge,
  capacity/eye/enchant бонусы, медитации, toggle/gate/sage) и оставляет только билд.
* Бесконечная чакра: override `getCloneChakra/getMaxCloneChakra/useCloneChakra/addCloneChakra` и
  stamina; при этом `CloneCooldowns` (личные, squad для impure — собственный якорь в
  persistentData сущности) и теги клонов не тронуты, поэтому КД техник сохраняются. Для impure
  отключены передача чакры владельцу/другим клонам (`chakraTransfer`, `dividedShare`), поедание
  зелий владельца и курьер (`tickPotionUse`/`tickCourier`), а self-heal арты получили КД
  (`self_emergency`, `self_medic`, `self_katsuyu`, `self_yin_yang`, `self_field_medic`).
* Режимы (`ImpurePlayerModes`): зеркало активных режимов владельца, если режим есть в снимке
  (`AbilityUnlocks.isUnlocked(snapshot, id)`); независимо от владельца в бою двойник сам входит
  в доступные ему режимы/глаза/режим мудреца/врата (врата до `EightGatesAbility.maxGates`) с
  личным КД `CloneCooldowns("mode:<id>")`; `Mirror`+авто объединяются, один глаз за раз,
  эффекты режимов применяются коротким обновлением (`ImpurePlayerModes.applyEffects`). Проверки
  режимов в CloneModes/CloneArms/CloneEyeTechniques/CloneSelfArts/CloneExtendedArts/CloneAdaptiveEvents
  и ModePower читают `ToggleState` из данных, а не `Player`-маркеры.
* Жизненный цикл: impure бессрочен (`remainingLifetimeTicks=MAX`, `isExpiredByClock=false`), не
  индексируется в `ShadowCloneIndex` (`shouldSyncCloneIndex=false`), не отзывается
  `CloneRecallAbility`, не спаррингует (`CloneSparringAbility`), не учитывается в
  `CloneModeStrain`/планировщике; `ShadowCloneEvents#onAttackOwnClone` не «попает» его ударом
  владельца; `ShadowCloneEvents#onLivingDrops`/`ImpureResurrectionEvents` не создают второй
  свиток. При смерти (`die`) `onImpurePlayerDeath` роняет свиток с 0 HP (если убил не владелец),
  при отзыве `dismissAll` возвращает свиток с текущим HP; `onLivingTick` и `ImpureSummonAI` не
  перезаписывают клоновские цели impure.
* Lang: `narutoaddon:impure_resurrection.desc` (en/ru), `item.narutoaddon.captured_mob_scroll.player`,
  `entity.narutoaddon.impure_player`.
