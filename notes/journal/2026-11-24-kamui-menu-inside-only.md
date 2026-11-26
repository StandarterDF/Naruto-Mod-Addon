# 2026-11-24 — Шаг к другу Камуи только изнутри Камуи

## Механика

* `KamuiJutsuAbility#openFriendMenu`: новый гейт `isInKamui` перед проверкой освоения. Вне кармана
  удержание без цели отвечает `jutsu.fail.kamui.onlyinside` («шагнуть к другу можно только
  изнутри Камуи»), меню не открывается. Порог 95 % (`VOID_MASTER_LEVEL`) сохранён.
* `KamuiJutsuAbility#travelToFriend`: та же проверка на сервере — выбор из меню, присланный
  кастером вне Камуи (поддельный пакет), отклоняется тем же сообщением до траты чакры.
* `KamuiJutsuAbility.COMBO`: `2221` → `2322`, вровень с живой раскладкой (`ComboLayout`:
  `"2322 kamui"`). Старый фолбэк ни на что не указывал (2221 в раскладке нет).
* Javadoc: `narutomod:kamui` → `narutoaddon:kamui`, `data/narutomod/dimension/` →
  `data/narutoaddon/dimension/` (файлы лежат под `narutoaddon`).

## Файлы

* Правки: `abilities/jutsus/KamuiJutsuAbility`, `lang/en_us.json` + `ru_ru.json`
  (новый ключ `jutsu.fail.kamui.onlyinside`, уточнён `narutoaddon:kamui.desc`).
* Заметки: `notes/techniques.md` (гейт измерения, актуальные цены 80/4/тик/60, неймспейс),
  `notes/friends.md` (гейт измерения), `notes/WEBChanges.md` (новая очередь).

## Проверка

`verify_all.py`: `check_lang`, `combos`, `assets` — PASS. `skill_tree` и `client_imports` — те же
унаследованные FAIL, что и до правки (дерево не трогали, новые клиентские импорты не добавляли:
ошибки в `PlayerAnimHandler`, `EntitySize`, `NarutoConfig`, `NarutoArmorItem`). Сборка и тест в
игре — за владельцем: удержание без цели вне Камуи должно дать `jutsu.fail.kamui.onlyinside`,
внутри Камуи с 95 % — список друзей.
