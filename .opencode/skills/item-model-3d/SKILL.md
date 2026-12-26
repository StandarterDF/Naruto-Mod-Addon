---
name: item-model-3d
description: Создание и правка 3D-моделей предметов аддона Naruto: пиксельный/фигурный OBJ, атлас, плоская иконка. Использовать на «сделай модельку для …», «замени плоскую модель оружия», «поправь OBJ».
---

# 3D-модели предметов (OBJ + атлас)

Скил описывает, как в этом проекте делается объёмная модель предмета: OBJ из пиксель-арта
или кубоидов, атлас, плоская GUI-иконка через `forge:separate_transforms` и обязательные
проверки. Два маршрута:

* **Пиксельное выдавливание** (оружие, тонкие предметы) — `VoxelModel`/`Layer` из
  `scripts/voxel_model.py`; эталон `tools/make_bone_multitool_model.py`.
* **Настоящий 3D из кубоидов** (миски, еда, округлые/полые фигуры, повёрнутые детали) —
  свой экспортёр в OBJ по `references/true-3d-cuboid-models.md`; эталон
  `tools/make_food_models.py`.

## Когда вызывать

- «Сделай модельку для костяного меча / нового оружия / предмета X»
- «Замени плоскую модель оружия на 3D», «переделай OBJ-модель», «поправь текстуру у модели»
- «Почему модель в руке перевёрнута / тёмная / без иконки в инвентаре»

## Что уже есть в скиле

| Файл | Назначение |
| --- | --- |
| `scripts/voxel_model.py` | Библиотека: `VoxelModel`, `Layer`, `put/span/fill/line`, сборка атласа со сваточ-блоками, экспорт OBJ/MTL/PNG, `icon_rows`, `asset_paths` |
| `scripts/render_preview.py` | Программный рендер `front/back/iso/iso2/side/fp` без запуска игры (numpy + Pillow из venv) |
| `scripts/validate_item_model.py` | Статическая проверка цепочки JSON → OBJ → текстуры |
| `references/forge-obj-format.md` | Как Forge читает OBJ, UV, `flip_v`, display-трансформы, атлас |
| `references/true-3d-cuboid-models.md` | Настоящие 3D-кубоиды: миски/еда, круги и полые венчики, UV атласа, поза в руке, 16×16 иконки |
| `references/pitfalls.md` | Типичные проблемы разработки: симптом → причина → решение |
| `templates/item.json`, `item_model.json`, `item_flat.json` | Заготовки трёх JSON-моделей предмета |
| `templates/make_item_model.py` | Копируемый скелет генератора в `tools/make_<item>_model.py` |
| `tools/make_bone_multitool_model.py` | Живой генератор-референс (палитра, маски, слои, иконка) |
| `tools/make_food_models.py` | Пакетный генератор-референс настоящих 3D-кубоидов (8 блюд: OBJ, атлас, 16×16 иконки) |

## Правила

- Текстуры предметов — только в легаси-каталог `assets/narutoaddon/textures/items/...`
  (множественное число); каталог `textures/gui/` в атлас не входит.
- Ассеты аддона — только в `assets/narutoaddon/...`. Файлы `assets/narutomod/...` (база и
  портированные копии) не править.
- GUI/ground/fixed всегда остаются плоской 16×16 иконкой: основная модель —
  `forge:separate_transforms`, `base` = OBJ-модель, `perspectives.gui/ground/fixed` = `*_flat`.
- В `*_model.json`: `loader: "forge:obj"`, ключ `"flip_v": true` (подчёркивание, не дефис),
  `"automatic_culling": false`, `"shade_quads": true`, `"emissive_ambient": false`.
- OBJ-геометрия: для плоских масок — `VoxelModel` из `voxel_model.py`; для настоящих
  объёмных фигур — кубоиды по `references/true-3d-cuboid-models.md` (переиспользовать
  `fmt_number`/`write_mtl` из `voxel_model.py`). В обоих случаях квады, явные нормали,
  намотка `cross · n > 0`. Руками OBJ/PNG/MTL не править — только генератор.
- Генерируемые модели и текстуры должны пересобираться одной командой; генератор хранить в
  `tools/make_<item>_model.py`. Для семейства однотипных предметов допустим один пакетный
  генератор (`tools/make_food_models.py`), пересобирающий всё семейство.
- Сгенерированные и тестовые артефакты — только внутри проекта (`tmp/`, `run/`), не в системный
  temp.
- Игру, dev-клиент и Gradle агент не запускает. Позу в руках, шейдеры и вид в игре проверяет
  владелец. Если менялся только контент/ассеты — сборка не нужна, но `verify_all.py` обязателен.
- Баланс/урон/гейт существующего предмета модель не меняет; не трогай Java-код, если об этом
  не просили.

## Шаги

1. **Найди предмет и его текущие файлы.** Проверь `assets/narutoaddon/models/item/<item>.json`
   (и `*_flat`, `*_model`), текстуры и класс предмета при необходимости. Если предмет новый —
   регистрация и вкладка через скил `add-item`.
   * Если предмет — настоящий 3D-объём (миска, еда, фигурная/полая деталь), а не плоская
     маска, шаги 2–4 делай по `references/true-3d-cuboid-models.md`: кубоиды → OBJ, атлас с
     padding, display для руки, 16×16 иконка рендером 3D-модели. Шаги 5–8 те же.
2. **Разбери референс на пиксели.** Выбери сетку (обычно ширина 40, высота 96, `px = 0.025`
   → 2.4 блока в высоту) и палитру из 4–6 тонов на материал. Определи, какие части будут
   отдельными слоями и какой у них `z0..z1` (лезвия тоньше, позвоночник/медальоны толще).
3. **Опиши детали как маски.** Скопируй `templates/make_item_model.py` в
   `tools/make_<item>_model.py` (или структуру `tools/make_bone_multitool_model.py`) и заведи
   `PALETTE`, функции `make_*()` для частей, слои `Layer(name, mask, z0, z1)` и иконку
   `ICON_ROWS`.
   Для 3D-объёма добавляй отдельные передние слои (`head_trim` и т.п.) и запекай контактную
   тень на нижележащем слое; так детали не сливаются.
4. **Собери модель библиотекой.** Импорт из скила:

   ```python
   import sys
   from pathlib import Path
   ROOT = Path(__file__).resolve().parent.parent
   sys.path.insert(0, str(ROOT / ".opencode/skills/item-model-3d/scripts"))
   from voxel_model import Layer, VoxelModel, put, span, fill, line, icon_rows, write_png, asset_paths

   paths = asset_paths("my_item", ROOT)
   model = VoxelModel(grid_w=40, grid_h=96, palette=PALETTE, background=PALETTE["b2"],
                      layers=[Layer("plate", make_plate(), 0.46, 0.54)])
   stats = model.export(paths["obj"], paths["texture"], paths["mtl"], material="bone",
                        title="My item", object_name="my_item")
   ```

   `VoxelModel.validate()`/`z_fighting()` вызываются при экспорте: одинаковые `z` у
   перекрывающихся слоёв — ошибка проектирования.
5. **Создай три JSON-модели** по шаблонам `templates/`:
   - `models/item/<item>.json` — `separate_transforms` (`templates/item.json`);
   - `models/item/<item>_model.json` — `forge:obj` + `display` (`templates/item_model.json`);
   - `models/item/<item>_flat.json` — `item/handheld` + `layer0` (`templates/item_flat.json`).
   Если категория предмета не оружие, поправь пути `textures/items/...` и `models/weapon/...`
   согласованно во всех трёх файлах и в генераторе. Для еды/расходников flat-модель —
   `parent: "item/generated"`, иконка 16×16.
6. **Сгенерируй и посмотри превью.** Обязательно открой `front.png` и `iso.png` глазами и
   итерируй силуэт/палитру/тени. Для позы в руке `render_preview.py` даёт лишь черновик
   (`fp.png` бывает тёмным/серым из-за грубого затенения и RGB без альфы): проверяй позу
   точной матрицей `T_hand @ display_matrix @ T_center` в кадре 16:9; детали —
   `references/true-3d-cuboid-models.md`. Финальную позу проверяет владелец в игре.
7. **Проверь статически** валидатором скила и общим гейтом:

   ```powershell
   .\.venv\Scripts\python.exe tools\make_bone_multitool_model.py
   .\.venv\Scripts\python.exe .opencode\skills\item-model-3d\scripts\render_preview.py --item bone_multitool --out tmp\bone_preview
   .\.venv\Scripts\python.exe .opencode\skills\item-model-3d\scripts\validate_item_model.py bone_multitool
   .\.venv\Scripts\python.exe .opencode\skills\verify-naruto-change\scripts\verify_all.py
   ```

8. **Отчитайся владельцу:** какие файлы созданы/изменены, что именно изображено, результат
   `validate_item_model.py` и `verify_all.py`, путь к превью; попроси проверить вид в руках в
   игре и при необходимости подправить `display`-трансформы.

## Готово, когда

- `validate_item_model.py <item>` печатает `PASS ... errors: 0` (warnings допустимы, но
  разберись с каждым).
- `verify_all.py` возвращает exit 0.
- Превью `front.png`/`iso.png` визуально читаются: силуэт узнаваем, детали не слились, цвета
  контрастны, иконка совпадает с моделью.
- В отчёте есть команды проверки и пометка, что игру проверяет владелец.

## Частые ошибки

| Что делают не так | Почему плохо | Как правильно |
| --- | --- | --- |
| `"flip-v": true` | Forge читает только `flip_v`; текстура переворачивается | `"flip_v": true` |
| Основная модель сразу `forge:obj` без `separate_transforms` | В инвентаре куб/тёмная иконка | `base` + `*_flat` для gui/ground/fixed |
| Ручная правка OBJ/PNG | Перезапись генератором, рассинхрон | Менять только `tools/make_<item>_model.py` |
| Одинаковый `z` у перекрывающихся слоёв | Z-fighting, мигание | Развести `z0/z1`; следить за предупреждениями `VoxelModel` |
| Материал `usemtl` не совпадает с ключом `textures` | Missing texture/profile | Одинаковое имя + `"particle"` |
| Текстура в `textures/item/` | Каталог не попадает в атлас | Только `textures/items/...` |
| Правка `assets/narutomod/...` | Задевает базовый мод | Только `assets/narutoaddon/...` |
| Оценка «по коду» без превью | Модель может быть слипшейся/бледной | Всегда рендерить и открывать `front.png`/`iso.png` |
| `fp.png` тёмный/серый/предмет обрезан, а `iso.png` странный | `render_preview.py`: фиксированный yaw/pitch без display, грубое затенение, RGB без альфы; узкий кадр | Не чинить модель под этот кадр: смотреть 3D-превью с точной display-матрицей в 16:9, финал — в игре |
| У миски в руке видна только стенка, верх не виден | Скопирован `[0,-90,25]` от оружия: он показывает бок, а не верх | Для миски X-поворот `[33,-90,0]` (наклоняет верх к игроку); еда/пайок — свои позы из `references/true-3d-cuboid-models.md` |
| Круглая миска выглядит квадратной / с дырами у венчика | Венчик собран 4 прямоугольниками, а не точной разностью внешнего и внутреннего круга | Строить круг/кольцо на сетке 0.5 и сливать в непересекающиеся прямоугольники; радиус бульона = радиус отверстия |
| Текстура OBJ перевёрнута по вертикали | В `vt` записан `v_png/16` при `"flip_v": true` (Forge делает `1-v`) | Писать `vt v = 1 - v_png`; для тайлов атласа — 1 px padding с повтором краёв |
| Иконка 16×16 «поплыла», данго/топпинги слились | Рендер 3D-модели в 16×16 с `margin=1` или 32×32 без нужды | Рендерить ортографически 3/4 сразу в 16×16 с `margin=2`; 32×32 даёт warning валидатора |
| При еде/поломке летят разноцветные куски атласа | В `textures.particle` указан весь атлас `*_model.png`; `BreakingItemParticle` режет спрайт на случайные четверти | `particle` = плоская 16×16 иконка (`narutoaddon:items/food/<id>` или легаси-путь); атлас — только для `atlas` |
| При еде/поломке летят чёрно-розовые (missingno) квадраты | `SeparateTransformsModel` берёт `particle` из обёртки `<id>.json` (`textures.particle`), а ключ добавлен только в `*_model.json` или не добавлен вовсе | Добавить `"textures": {"particle": ...}` в `<id>.json` с `separate_transforms`; путь — плоская иконка; продублировать в `*_model.json` |
| Предмет в руке закрывает полэкрана | `scale` 1.05–1.10 и сдвиг к центру `[-7.5, 8, -3]` | Для мисок `scale 0.72`, `translation [-4, 4, -3]`; еда 0.78–0.84; цель ~30–35 % ширины кадра |
| Запуск Gradle/игры агентом | Нарушение правил проекта, zombie-демоны | Сборку и игру проверяет владелец |

## Дополнительно

- `references/forge-obj-format.md` — координаты, UV, атлас, `flip_v`, display-трансформы.
- `references/true-3d-cuboid-models.md` — настоящие 3D-кубоиды: еда/миски, UV атласа, позы
  в руке, 16×16 иконки, проверенные команды.
- `references/pitfalls.md` — подробный разбор проблем разработки моделей.
- Сверка и доводка формы по референсу/чертежу (замер силуэта, side-by-side превью) —
  отдельный скил `model-reference-match`.
- `templates/` — JSON-заготовки `item.json`, `item_model.json`, `item_flat.json` и скелет
  генератора `make_item_model.py`.
- Примеры-эталоны: `tools/make_bone_multitool_model.py` (пиксельное выдавливание),
  `tools/make_food_models.py` (настоящие 3D-кубоиды), `validate_item_model.py nuibari` и
  `validate_item_model.py kiba` (проверка на уже существующих OBJ-оружиях).
