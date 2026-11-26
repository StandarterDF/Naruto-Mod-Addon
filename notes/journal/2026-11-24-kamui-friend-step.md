# 2026-11-24 — Камуи: шаг к другу из удержания без цели

## Механика

* Удержание Камуи (≥ `MIN_CHANNEL`) с пустым прицелом больше не отвечает «тянуть некого»: сервер
  собирает список друзей (`FriendsSavedData#friendsOf`, имена из `nameOf`, онлайн — через
  `PlayerList#getPlayer`) и шлёт `ClientboundKamuiFriendsPacket`. Онлайн-друзья идут первыми, офлайн
  остаются в списке серыми. Меню и шаг открыты **только с 95 % освоения Камуи**
  (`VOID_MASTER_LEVEL = 0.95`); ниже — сообщение `jutsu.fail.kamui.mastery`.
* `KamuiJutsuAbility#travelToFriend` принимает выбор только пока живо окно, открытое настоящим
  удержанием (`FRIEND_MENU_UNTIL`, 60 с). Дальше — повторная проверка освоения,
  `kamuiEnabled` / `kamuiFriendTravel`, Шарингана, `Friends.areFriends`, онлайна друга и чакры,
  затем `transfer` кастера к другу (в любое измерение), `playWarp` с обеих сторон и сообщения
  кастеру и другу.
* Цена шага — `FRIEND_STEP_COST = PULL_COST` со скидкой освоения; считается через
  **зарегистрированный** инстанс `NarutoAbilities.KAMUI`, иначе `Mastery.idOf` на `new
  KamuiJutsuAbility()` возвращает null и скидка/порог молча превращаются в ноль/полную цену.
* **Бесконечное пребывание моба в Камуи** теперь тоже с 95 %: `banishTicks` сравнивает с
  `VOID_MASTER_LEVEL`, а не с `Mastery.FULL_LEVEL` (0.99). Друг, изучивший Камуи сам, по-прежнему
  выходит тапом без таймера.
* У кастера, которого когда-то затянули в пустоту, снимается `BANISH_RETURN`, чтобы таймер не утащил
  его позже.
* Если друзей нет или никто не в сети — сообщение и звук, меню не открывается. Конфиг —
  `[server.kamui] kamuiFriendTravel` (по умолчанию `true`).

## Файлы

* Новые: `network/s2c/ClientboundKamuiFriendsPacket`, `network/c2s/ServerKamuiTravelPacket`,
  `client/gui/KamuiFriendsScreen`.
* Правки: `abilities/jutsus/KamuiJutsuAbility` (`pullTarget` → `openFriendMenu`, `travelToFriend`,
  `friendTravelCost`), `network/PacketHandler` (регистрация), `config/NarutoConfig`,
  `lang/en_us.json` + `ru_ru.json` (включая новый `narutoaddon:kamui.desc`).
* Заметки: `notes/techniques.md`, `notes/friends.md`, `notes/WEBChanges.md`.

## Проверка

`verify_all.py`: `check_lang`, `combos`, `assets` — PASS. `skill_tree` и `client_imports` — те же
унаследованные FAIL, что и до правки (22 замечания дерева и 7 клиентских импортов), к этой задаче
отношения не имеют. Сборка и тест в игре — за владельцем.
