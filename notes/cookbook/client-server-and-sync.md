---
domain: client-server-and-sync
title: Клиент/сервер, синк и жизненный цикл игрока
tags: [sync, nbt, dedicated-server, capability, toggle, lifecycle]
signatures:
  - "NoClassDefFoundError"
  - "net.minecraft.client"
  - "Minecraft.getInstance"
  - "field was not located"
  - "toggle is active only on client"
  - "mob still moves while rooted"
updated: 2026-11-25
---

## Инвариант

Выделенный сервер не загружает клиентские классы вообще: импорт `net.minecraft.client.*` внутри
`Ability`, события или пакета проходит в дев-клиенте и падает `NoClassDefFoundError` в `run-server`.
Данные игрока живут в капабилити: то, что видит клиент, едет NBT-снапшотом, а не `@Sync` на вложенном
`NinjaData` (sekclib рефлексит адаптер `AddonNinjaData`). Состояние привязано к телу и должно
завершаться на смерти, смене измерения и выходе.

## Симптом → Причина → Рецепт

| Симптом / строка в логе | Причина | Что делать |
| --- | --- | --- |
| `NoClassDefFoundError: net/minecraft/client/...` на сервере | Клиентский импорт вне `client/`/`mixin/client/` | `client_import_scan.py` в `verify_all.py`; вынести код в общий слой, дернуть клиент через пакет |
| `BootstrapMethodError: Attempted to load class net/minecraft/client/gui/screens/Screen for invalid dist DEDICATED_SERVER` при `PacketHandler.init` | Лямбда внутри `Handler` S2C-пакета напрямую упоминает `Minecraft` или `new ...Screen`; JVM верифицирует её при загрузке `Handler` на сервере | Тело клиентского действия — в `client/ClientPacketActions` (общие типы аргументов), в `Handler` только вызов helper'а внутри `DistExecutor.unsafeRunWhenOn(Dist.CLIENT, ...)` |
| Поле капабилити не обновляется на клиенте | `@Sync` на `NinjaData` не работает; нужен снимок | Добавить поле в `serializeSyncNBT`/`deserializeSyncNBT` (`AddonDataSync`), при `minTicks` — трекер |
| Всё видят только владелец, а не другие игроки | Не выставлен `syncGlobally` (как у Хенге) | Включить глобальную рассылку для тех полей, которые должны видеть все |
| Аура/кольцо сфер видны только владельцу | Рендер удалённого игрока читает owner-only capability | Рассылать отдельный компактный render-state (`AuraBroadcast`, `OrbBroadcast`) на tracking/login/изменение |
| Затухание HUD/сенсинга вдвое быстрее | `ClientTickEvent` обрабатывается и на `START`, и на `END` | Ставить `if (event.phase != END) return;` в общем клиентском tick-обработчике |
| Name tag не скрывается или бросает исключение | `RenderNameTagEvent` — `@HasResult`, а не `@Cancelable` | Использовать `event.setResult(Event.Result.DENY/ALLOW)`, не `setCanceled` |
| Два Хенге одного типа двигаются по состоянию первого | Общий статический stand-in моб и общий таймер анимации | Держать stand-in и `lastWalkTick` на каждого игрока (`Map<Integer, ...>`), чистить на смене уровня/выходе |
| Стойка «включена», но не тикает | Два набора тогглов: аддон и база; проверка через `contains` видит только свой | Всегда `ToggleState.isActive(ninjaData, id)` |
| Техника висит после респавна/выхода | Не очищены заёмные состояния в `PlayerEvent.Clone`/`PlayerLoggedOutEvent` | Снимать стойки, каналы (`HandleEnded`), призывы и ауры на всех трёх путях |
| Масштаб/камера откатываются после смены измерения | Клиентское тело пересоздаётся | Отправить размер заново (`SizeEvents#onChangedDimension`), пересчитать хитбокс |
| Прибитый моб всё равно ползёт/лезет (паук) | `LivingTickEvent` срабатывает до ванильного `aiStep/travel`; обнуление скорости слишком раннее | Отменять `LivingEntity#aiStep` в HEAD-миксине и сохранять якорь X/Y/Z, восстанавливая его в tail-миксине `tick`; вниз разрешать только оседание до земли |

## Общие правила профилактики

- `noPhysics` сбрасывается каждый тик в `Player#tick` — движения ставить в `LivingTickEvent` на обеих сторонах.
- «Прозрачность» спектатора — отдельные проверки в рендере, а не `noPhysics`; нужны `Phasing*`-миксины.
- Переживающее перезаход — в `serializeNBT`, сервер-only — ни в NBT, ни в снимок.
- Смерть отнимает немного mastery со всех техник, кроме `keepInventory` (`Mastery.applyDeathDecay`).
