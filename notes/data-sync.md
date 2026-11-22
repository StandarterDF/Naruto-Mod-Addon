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
* В клиентский снимок сейчас входят: `doubleJumpReady`, `gudodamaForm`, `gateCount`, `sageMode`,
  `sixPathsOrbs`, `sealVesselIntegrity`, `sensingRadius`, `nightVisionTicks`, `hengeTarget`,
  `hengeEntityType`, `hengeName`, `absorption`, `toggleAbilities`, `eyeSeninBonus`,
  `enchantSeninBonus`, `seninCapacityBonus`.
* **`maxSeninMana` — не просто конфиг.** Он складывается из настроек, глаз, зачарований, дерева и
  `seninCapacityBonus` от живых клонов сенин-медитации. Последний пересчитывается на сервере каждый
  тик из клонов, которых клиент не видит, поэтому он обязан ехать в снимке. Без него HUD знал меньшее
  «потолок», а `deserializeNBT` зажимал присланный `seninMana` по нему — полоска показывала меньше,
  чем сервер (например, «240/240» вместо «340/340»). В `deserializeSyncNBT` снимок заново применяет
  `seninMana` **после** чтения всех бонусов ёмкости (глаз, зачарование, клоны).
