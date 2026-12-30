---
name: update-site
description: Обновить сайт-вики (docs/) после изменений в коде аддона Naruto — сверить сайт с кодом, применить очередь notes/WEBChanges.md, перегенерировать данные и страницы, прогнать проверки. Использовать, когда просят «обнови сайт», «обнови вики», «подтяни docs», «на сайте устаревшие данные», «примени WEBChanges».
---

# Обновление сайта (docs/)

Скил — явное исключение из правила «агент не правит `docs/`»: его запускают, когда владелец
просит обновить сайт. Если скил не загружен, действует старое правило — правки кода только
дописывают пункты в `notes/WEBChanges.md`. Пуш, коммит и релиз — только по прямой просьбе.

Сайт — статическая вики в `docs/` (в том же git-репозитории, не подмодуль) на GitHub Pages.
Часть страниц и файлов генерируется скриптами `tools/build_docs_*.py` / `tools/jutsu_facts.py`,
часть — ручная (`docs/*.html`, `docs/jutsu-mechanics.json`, `docs/style.css`, `docs/app.js`).
Числа и описания на сайте должны совпадать с кодом текущей версии, а не с `notes/` и не с памятью.

Все команды — из корня репозитория, Python — только из `.venv`:

```powershell
$py = ".\.venv\Scripts\python.exe"
```

## 1. Найти базу: когда сайт обновляли последний раз

```powershell
git log -1 --format="%h %cs %s" -- docs/
git status --short -- docs
git log -5 --format="%h %cs %s" -- docs
```

Запомни хеш и дату последнего коммита, который трогал `docs/` — это **база сверки**.
Если `docs/` уже грязный (есть незакоммиченные правки сайта) — разберись с ними до начала,
не затирай чужую работу: посмотри `git diff -- docs` и учти их в чек-листе.
Дата в подвале страниц (`Обновлено: DD.MM.YYYY`) должна соответствовать этой базе/дате правок,
руками её не правь (см. шаг 5).

## 2. Собрать всё, что изменилось после базы

Учитывай и закоммиченное после базы, и незакоммиченное рабочее дерево — сайт мог отстать от обоих:

```powershell
git log <база>..HEAD --oneline -- src notes
git diff --stat <база> -- src notes
git status --short | Where-Object { $_ -match '^(.. )?(src|notes)/' }
git diff --stat
```

Источники изменений по убыванию важности:

1. `notes/WEBChanges.md` — очередь заданий по сайту; прочитай файл целиком от начала до конца
   (новые пункты сверху, применённые могли остаться в тексте).
2. Коммиты и диффы `src/main/java/**`, `src/main/resources/assets/narutoaddon/lang/*.json`,
   `data/**` после базы — реальные изменения техник, предметов, рецептов, лута, структур, конфига.
3. `notes/journal/*.md` с датой после базы (датированные пакеты правок) и изменения
   `notes/techniques.md`, `notes/combos.md`, `notes/config*`/`notes/modes*` — что было доделано,
   что осталось хвостом.
4. `notes/TODO.md`, `notes/ERRORs.md` — только чтобы понять, что из изменений ещё не доделано
   и не должно попасть на сайт как «готовая механика».

## 3. Составить чек-лист «что доделано / что не доделано»

Для каждого изменения определи, видно ли оно игроку и на каких страницах:

| Изменение | Куда на сайте |
| --- | --- |
| Техника: новая/удалена, комбо, цена, КД, урон, механика, описание | `docs/techniques/<slug>.html`, `techniques.html`, `jutsu-data.json`, `jutsu-facts.json`, `jutsu-mechanics.json`, `search-index.js` |
| Комбо/раскладка меню техник | `techniques.html`, карточки техник, `jutsu-data.json` |
| Узел дерева скилов, ветки, цены, prerequisites | `skills.html`, `skills-tree-data.js`, `search-index.js` |
| Предмет, оружие, броня, свиток, рецепт, лут, торговля | `items.html`, `recipes-data.js`, `get-techniques.html`, `search-index.js` |
| Режим/додзюцу, их числа и механики | `modes-*.html`, `modes.html`, `mode-damage.html`, `dojutsu`-разделы |
| Опция сервера (`NarutoConfig`) | `config.html` |
| Мир, структуры, биомы, Камуи | `world.html`, `structures.html` |
| Клоны, рабочие, ИИ | `clones.html` |
| Механики освоения, чакры, стамины, медитации | `mastery.html`, `basics.html` |
| Тексты/описания из `lang/*.json` (en/ru) | соответствующие страницы |
| Новая сущность/снаряд, визуал, звуки | страница техники/предмета/мира, если влияет на игрока |

Затем **сверься с кодом**, а не только с `notes/`:

- числа — из Java-констант/`NarutoConfig`/`Skill.java`/`ComboLayout.java`, стоимость из
  `masteryCost(...)`, КД из `registerCooldown(...)`;
- описания и названия — из `lang/ru_ru.json` и `lang/en_us.json` (ключи вида
  `narutoaddon:<path>`/`.desc`, `item.narutoaddon.*`, `naruto.skill.*`);
- рецепты/лут/структуры — из `data/narutoaddon/**`;
- если пункт `WEBChanges.md` расходится с кодом — прав код, ориентируйся на код и отметь
  расхождение в отчёте;
- пункт, который в коде не реализован или реализован частично, переноси как «не доделано»
  (не выдавай на сайте за готовое).

Полезный черновик статуса очереди:

```powershell
& $py tools/webchanges_audit.py --out tmp/webchanges_audit.md
```

Отчёт покажет, какие формулировки из `WEBChanges.md` ещё встречаются на заявленных страницах
(STALE) и что уже применено. Читай его как подсказку, окончательное решение — по коду.

## 4. Обновить сайт

Сначала правь **источники**, потом генерируй — не наоборот:

- ручные страницы `docs/*.html` (категории, основы, FAQ, config, items и т.п.) — прямо в HTML;
- `docs/jutsu-mechanics.json` — ручные абзацы `feels` / `limits` / `interactions` для страниц
  техник; числа туда НЕ пишутся (их генерирует скрипт из кода);
- страницы `docs/techniques/*.html` с пометкой `<!-- generated by tools/build_docs_jutsu_pages.py`
  — НЕ правь руками, они перезаписываются: меняй `jutsu-mechanics.json`, `jutsu-data.json`
  (существующие строки сохраняются как overrides: название, категория, описание и т.п.),
  `techniques.html` (ячейка «Что делает» перекрывает `desc`) и код/`lang`;
- `docs/techniques.html` — таблицы техник, ссылки, порядок; недостающие строки дописывает
  `--table`, но ручные строки скрипт не трогает;
- `docs/style.css`, `docs/app.js`, `docs/craft.js`, `docs/skills-tree.js` — вручную, если меняется
  поведение/вёрстка (метку `?v=` у `style.css` потом проставит `build_docs_search.py`);
- `docs/forgeupdatefile/narutomod.json` **не трогать**.

Сгенерировать данные и страницы в правильном порядке:

```powershell
& $py tools/jutsu_facts.py                    # docs/jutsu-facts.json из NarutoAbilities/Skill
& $py tools/build_docs_jutsu.py --extract     # docs/jutsu-data.json из реестра + lang + ComboLayout
& $py tools/build_docs_jutsu.py --table       # недостающие строки в docs/techniques.html
& $py tools/build_docs_jutsu_pages.py --write # docs/techniques/*.html + ссылки/комбо в techniques.html
& $py tools/build_docs_skills.py              # таблицы дерева в docs/skills.html + skills-tree-data.js
& $py tools/build_docs_recipes.py             # docs/recipes-data.js + иконки в docs/assets
& $py tools/apply_docs_nav.py --apply         # шапка/сайдбар/подвал и дата «Обновлено» на всех страницах
& $py tools/build_docs_search.py              # docs/search-index.js + метка style.css?v=
```

Если скрипт создал новую технику/предмет, проверь, что она реально появилась
на нужной странице и в `techniques.html`/`skills.html`, а не только в JSON.

## 5. Закрыть очередь и проверить

1. **Обязательно очистить очередь `notes/WEBChanges.md`.** Как только пункт применён — сразу
   удали его из файла (не копи в «Применено» и не оставляй «на потом»): очередь должна содержать
   только реально невыполненные задания, иначе она копится, потому что все только дописывают и
   никто не удаляет. Невыполненные пункты оставь с пометкой, почему не сделаны (нет в коде /
   ждёт решения владельца). Если правка изменила поведение, но пункта в очереди не было — сайт
   всё равно обновляется; новый пункт в очередь не добавляй, если он уже применён.
   Проверь файл после правки: применённых пунктов в нём быть не должно.
2. Все проверки обязаны вернуть 0:

```powershell
& $py tools/build_docs_jutsu.py --check
& $py tools/build_docs_jutsu.py --table-check
& $py tools/build_docs_jutsu_pages.py --check
& $py tools/build_docs_skills.py --check
& $py tools/build_docs_recipes.py --check
& $py tools/apply_docs_nav.py --check
& $py tools/build_docs_search.py --check
& $py tools/webchanges_audit.py --fail-on-stale
```

`build_docs_search.py` проверяет все `href`/`src`, якоря, дубли `id` и полноту сайдбара;
`apply_docs_nav --check` — что шапка/подвал/дата совпадают с модулем `docs_nav.py`.

3. Просмотри `git diff --stat -- docs` и глазами проверь ключевые страницы; убедись, что дата
   в подвале обновилась и что не осталось битых ссылок/якорей.
4. Отчёт владельцу: что изменено на сайте (таблица страниц и суть), какие пункты
   `WEBChanges.md` применены, что осталось в очереди и почему, какие проверки прогнаны и их
   результат. Коммит/пуш — только если владелец попросил.

## Частые ошибки

- Сверять сайт с `notes/` вместо кода — `notes/` тоже могут отставать; истина в `src/`.
- Править сгенерированную страницу техники или `search-index.js` руками — перезапишется.
- Запускать `build_docs_search.py` до `apply_docs_nav.py --apply` — метки/подвал разъедутся.
- Оставить в `WEBChanges.md` применённый пункт — очередь копится (все только дописывают, никто
  не удаляет), следующая сверка снова покажет STALE. Применённое удаляется сразу.
- Забыть про незакоммиченные изменения в рабочем дереве: база по `git log` их не видит.
- Менять `docs/forgeupdatefile/narutomod.json` или дату в подвале вручную.
