# Как устроена связка JSON → OBJ → атлас в Forge 1.20.1

Короткий справочник к скилу `item-model-3d`. Проверено на `bone_multitool` и портированных
мечах (`nuibari`, `kiba`, `kabutowari`).

## 1. Цепочка моделей предмета

```
assets/narutoaddon/models/item/<item>.json          # forge:separate_transforms
├── base            → narutoaddon:item/<item>_model # forge:obj (3D в руках)
└── perspectives:
    ├── gui         → narutoaddon:item/<item>_flat  # item/handheld, плоская иконка
    ├── ground      → narutoaddon:item/<item>_flat
    └── fixed       → narutoaddon:item/<item>_flat
```

* `models/item/<item>_model.json` — `loader: "forge:obj"`, путь `model` указывает на OBJ
  (`narutoaddon:models/weapon/<item>.obj`), `textures` сопоставляет имя материала из OBJ
  (`usemtl <name>`) с PNG (`narutoaddon:items/weapons/model/<item>_0`). Обязательно добавь
  `"particle"` — иначе частицы поломки/пыли получат missing texture. Для `particle` лучше
  отдельный квадратный спрайт (плоская иконка), а не многотайловый атлас: иначе частицы
  еды/поломки режут атлас на случайные куски и выглядят мусором. Для
  `forge:separate_transforms` этот `particle` ещё и прописывается в `textures` обёртки
  `<item>.json` — `SeparateTransformsModel` читает его оттуда.
* `models/item/<item>_flat.json` — `parent: "item/handheld"`, `textures.layer0`:
  `narutoaddon:items/weapons/<item>`.
* Для отдельного предмета вне категории оружия пути могут отличаться (например, `items/equipment/...`),
  но структура `separate_transforms` та же.

## 2. Где лежат файлы

| Что | Путь |
| --- | --- |
| Атлас 3D-модели | `assets/narutoaddon/textures/items/weapons/model/<item>_0.png` |
| Плоская иконка 16×16 | `assets/narutoaddon/textures/items/weapons/<item>.png` |
| OBJ / MTL | `assets/narutoaddon/models/weapon/<item>.obj` / `.mtl` |
| JSON-модели | `assets/narutoaddon/models/item/<item>*.json` |

Важно: каталог `textures/items/` — **множественное число** (легаси-путь). Атлас
`assets/minecraft/atlases/blocks.json` подключает каталоги `items/` и `blocks/`; файл в
`textures/item/` (единственное число) игра не увидит. `textures/gui/` в атлас не входит вообще.

`assets/narutomod/...` — копии/ассеты базового мода, их не правим. Все новые ассеты аддона —
в `assets/narutoaddon/...`.

## 3. Координаты пиксельной сетки

* Модель — сетка пикселей `(col, row)`, `row 0` внизу, `+X` вправо, `+Y` вверх, `+Z` к
  зрителю (лицевая сторона). Задняя сторона — зеркальная по X.
* Один пиксель = `px = 0.025` блока (40×96 клеток → высота 2.4 блока, как у мечей аддона).
* Центр по X/Z — `0.5`, то есть сетка шириной `grid_w` ставится так, что пара центральных
  столбцов straddle `x = 0.5`. Это совместимо с `display`-трансформами существующих OBJ-оружий.
* Слой `Layer(mask, z0, z1)` — 2D-маска, выдавленная от `z0` (зад) до `z1` (перед). Передняя
  и задняя грани получают по одному текселю атласа на клетку; боковые грани — затенённый
  сваточ цвета клетки. Разная толщина слоёв даёт объём (лезвия тоньше, медальоны толще).

## 4. UV, PNG и `flip_v`

* Текстура — PNG power-of-two (у нас 128×128, RGBA/RGB). Дизайн-область лежит в `(8, 8)`:
  клетка `(c, r)` → пиксель `(8 + c, 8 + (grid_h - 1 - r))`. Справа — 2×2 сваточ-блоки для
  каждого цвета: `+Y` (светлее ×1.10), `-Y` (темнее ×0.70), `+X` (×0.84), `-X` (×0.74).
* UV каждой грани указывает в **центр тексела** (`(px + 0.5) / width`), поэтому фильтрация и
  мипмапы не размывают пиксель-арт и не сосут соседние клетки. `v` в OBJ растёт вверх:
  `v = 1 - (py + 0.5) / height`.
* В JSON обязательно `"flip_v": true` (подчёркивание). Forge 1.20.1 читает именно `flip_v`;
  ключ `flip-v` с дефисом молча игнорируется, и развёртка едет по вертикали.
* При загрузке PNG строка 0 — верх изображения; стандартная OBJ-развёртка (v=0 снизу) плюс
  `flip_v: true` даёт правильную ориентацию.

## 5. OBJ и загрузчик Forge

* В OBJ пишем `v`, `vt`, `vn`, `o`, `mtllib`, `usemtl` и грани `f v/vt/vn`. Генератор
  `voxel_model.py` пишет **квады** (4 вершины) с явными нормалями и проверяет намотку:
  `(p1-p0)×(p2-p0) · n > 0`. Квады — родной формат `BakedQuad`; Forge всё равно приводит
  любую грань к 4 вершинам (треугольник дополняет дублем последней), поэтому квады чище.
* `automatic_culling: false` обязателен: кастомная геометрия не лежит на гранях блока 0/1,
  и Forge не должен отсекать грани по позиции.
* `shade_quads: true` — иначе грани не получают направленное затенение и объём пропадает.
* `emissive_ambient: false`, `flip_v: true`.
* Имя материала в `usemtl` должно совпадать с ключом в `textures` JSON (у нас `bone`).
* MTL рядом с OBJ (`mtllib <item>.mtl`, `newmtl bone`) нужен для полноты; Forge берёт
  текстуру из JSON-маппинга, но отсутствие файла из `mtllib` ломает часть инструментов/логов.

## 6. Display-трансформы (поза в руках)

Порядок в `ItemRenderer`: к позе сначала применяется display-трансформ модели
(`translate(translation/16) → rotationXYZ → scale`), затем общий сдвиг `(-0.5, -0.5, -0.5)`.
Превью в `render_preview.py` повторяет этот порядок.

Рабочая база для **одноручного оружия высотой 2.4** (взята у `nuibari` и остальных портированных):

```json
"thirdperson_righthand": {
  "rotation": [0, -90, 0],
  "translation": [0.0, -2.5, 2.001],
  "scale": [0.625, 0.625, 0.625]
},
"firstperson_righthand": {
  "rotation": [0, -90, 25],
  "translation": [1.13, 1.6, 1.13],
  "scale": [0.68, 0.68, 0.68]
}
```

* `thirdperson_lefthand` — зеркальные `rotation: [0, 90, 0]`, трансформ тот же.
* `firstperson_lefthand` — `[0, 90, -25]`, трансформ тот же.
* Если модель выше/шире (двуручный великий меч) или её рукоять лежит не в нижней четверти
  модели, `translation`/`scale` подбираются: смотри `kiba_model.json` (`scale 0.875`,
  `translation [0, 2.62, 2.001]`) и `kabutowari_model.json`.
* `gui`/`ground`/`fixed` в 3D `*_model.json` можно оставить базовыми — при
  `forge:separate_transforms` они всё равно заменяются на flat-модель.
* Первое приближение позиции в руке проверяй `render_preview.py` (кадр `fp.png`), финальную
  позу — только в игре (это делает владелец).
* В `models/item/<item>.json` (сам предмет) `layer0` нет намеренно: статический чекер
  `asset_registry_check.py` выдаёт по такому файлу warning `no layer0 in model`, это нормально
  для `separate_transforms` (так же у `nuibari`, `kiba`). Главное, чтобы `layer0` был у
  `*_flat.json`.
