# Синхронизация данных игрока

> Часть разбитого справочника (бывший `AGENT_NOTES.md`). Индекс — `notes/README.md`.

* Capability-провайдер аддона — `AddonNinjaData` (`capabilities/AddonNinjaData.java`), а `@Sync`-поля
  объявлены во вложенном классе `NinjaData`. sekclib обходит поля `AddonNinjaData`, поэтому аннотация
  `@Sync` на полях `NinjaData` **ничего не синхронизирует**. Любое утверждение в этом файле про
  «синк через `@Sync`/трекер» — устаревшее; поля едут только через NBT-снимок.
* Реальная синхронизация — NBT-снимком: `network/AddonDataSync.java` (полный снимок при логине +
  дельта каждые 10 тиков по хэшу тега) → `ClientboundAddonDataPacket` → `INinjaData#deserializeSyncNBT`.
* Снимки разделены: `serializeNBT()`/`deserializeNBT()` — сохранение на диск и копирование при смерти
  (в них **нет** сессионных полей); `serializeSyncNBT()`/`deserializeSyncNBT()` — клиентский снимок
  (базовый + сессионные поля).
* Поле, нужное клиенту: добавить в `serializeSyncNBT()`/`deserializeSyncNBT()`. Поле, которое не должно
  переживать перезаход: только туда, **не** в `serializeNBT()`. Серверное поле: никуда.
* **Сессионные поля в `serializeSyncNBT()`** (есть в снимке, **нет** в `serializeNBT()`):
  `gateStartedAt`, `gateElapsed`, `gateStrain`, `gateStrainBaseline`, `gateDPS`, `gateCount`,
  `gudodamaForm`, `sageMode`, `sixPathsOrbs`, `tenseiganOrbs`, `sealVesselIntegrity`,
  `sensingRadius`, `nightVisionTicks`, `hengeTarget`, `hengeEntityType`, `hengeName`, `absorption`,
  `toggleAbilities`; часы режимов `modeClocks` (`startedAt`, `elapsed`); `modeStrain` и
  `modeStrainBaseline` (карты по id техники); `restedTimer`; запас батарей `batteryStored` /
  `batteryTotal`; снимок прогноза HUD `modeResourceCurrent`, `modeResourceRegen`,
  `modeResourceDrain`, `modeResourceNet`, `modeRemainingSeconds`, `seninRemainingSeconds`;
  бонусы ёмкости сенина `eyeSeninBonus`, `enchantSeninBonus`, `seninCapacityBonus` (записаны в
  `serializeSyncNBT()` и прочитаны в `deserializeSyncNBT()`, в `serializeNBT()` их нет).
  Все они пересчитываются заново на сервере — после релога Врата и стойки стартуют «свежо».
* **Персистентные поля, которые тоже едут в снимке** (базовый `serializeNBT()` внутри
  `serializeSyncNBT()`): `doubleJumpReady`, `bossMilestones`, `guidebook` и остальные сохранённые
  данные. Журнал `guidebook` пишется **и на диск**, поэтому это не session-only поле.
* `wither_sword_unlock` — не отдельное поле `NinjaData`, а одна из строк внутри набора
  `claimedBossMilestones`, который сериализуется под тегом `bossMilestones` (вместе с
  `elder_guardian`, `wither`, `ender_dragon`, `six_paths_dragon`, `warden`, `warden_six_paths`).
* `modeStrain`/`modeStrainBaseline` и `gateStrain`/`gateStrainBaseline` **не пишутся в сохранение мира**:
  они существуют только в серверной сессии и в клиентском снимке. То же верно для `gateStartedAt`,
  `gateElapsed`, `gateDPS` и часов `modeClocks`.
* **`maxSeninMana` — не просто конфиг.** Он складывается из настроек, глаз, зачарований, дерева и
  `seninCapacityBonus` от живых клонов сенин-медитации. Последний пересчитывается на сервере каждый
  тик из клонов, которых клиент не видит, поэтому он обязан ехать в снимке. Без него HUD знал меньшее
  «потолок», а `deserializeNBT` зажимал присланный `seninMana` по нему — полоска показывала меньше,
  чем сервер (например, «240/240» вместо «340/340»). В `deserializeSyncNBT` снимок заново применяет
  `seninMana` **после** чтения всех бонусов ёмкости (глаз, зачарование, клоны).
