# 2026-12-28 — Котоамацуками подчиняет только боссов заказов 1–4 тира

## Механика

* `KotoamatsukamiAbility` подчиняет **только заказных боссов картографа 1–4 тира**
  (`MobArts.isContractTarget` + `TAG_CONTRACT_TIER` 1..4): для них нет лимита 50× max HP,
  и они идут через `GenjutsuEvents.applyIrresistible` (игнорирует иммунитет иллюзиониста/
  заказной цели, половинную длительность `ninja` и `isKaiShielded`).
* Ванильные/Forge-боссы (`forge:bosses`, Wither, Ender Dragon, Warden, Elder Guardian),
  заказы 5 тира и прочие крупные тела (`MobArts.isBossBody`) получают отказ в
  `handleCost`/`performServer` с сообщением `jutsu.fail.kotoamatsukami.boss`.
* Обычные мобы идут через прежний `GenjutsuEvents.apply` с лимитом 50× max HP и всеми
  обычными проверками; обычное гендзюцу не менялось.
* `MobArts.needsKai`/`castKai` не дают боссу снять активное Кото через Кай (`underKoto`).
* Обновлены описания/подсказка Котоамацуками в `en_us.json` и `ru_ru.json`.

## Проверка

* `javac` изменённых классов (JDK 17) — `JAVAC_OK`.
* `verify_all.py` — все проверки PASS, exit 0.
* Игровые сценарии (Кото на боссе заказа 1–4 тира; отказ на Warden/Wither/драконе/страже и
  заказе 5 тира; обычное гендзюцу на них по-прежнему ограничено) — за владельцем.
