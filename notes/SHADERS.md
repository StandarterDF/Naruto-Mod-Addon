# SHADERS — что уже есть и какие шейдеры стоит написать

Документ-предложение: где в аддоне имеет смысл добавить собственный GLSL, что это даст
визуально, в какой файл и в какую точку рендера это вставляется, какие нужны uniforms, чем
платим по производительности и как не сломать совместимость с шейдерпаками.

Сейчас шейдеров в аддоне ровно три точки, и две из них — не «эффекты», а инфраструктура:

| Что | Файлы | Как работает | Ограничение |
| --- | --- | --- | --- |
| Пост-эффект Бьякугана | `assets/narutoaddon/shaders/core/byakugan_grade.{json,vsh,fsh}`, `client/ByakuganPostEffect.java` | свой `ShaderInstance`, копия экрана в `TextureTarget`, fullscreen-квад в `AFTER_LEVEL`; fade по `ClientSensingData` | не использует `GameRenderer.postEffect` (Terramity чистит его каждый тик); под шейдерпаком пропускается |
| Вихрь Камуи | `shaders/core/kamui_swirl.{json,vsh,fsh}`, `client/vortex/KamuiVortexRenderer.java` | копия экрана в `TextureTarget`, ручной fullscreen-quad в `AFTER_LEVEL` | геометрия и копирование экрана зашиты в рендерер |
| Тело Бьякугана сквозь стены | `shaders/core/byakugan_body.{json,vsh,fsh}`, `client/renderer/SensingEspRenderer.java` | `POSITION_COLOR_NORMAL`, `ViewMat`/`Time`/`CameraY`; fresnel-контур и поток чакры по нормали квада | фолбэк на `POSITION_COLOR` под шейдерпаком/при ошибке загрузки |
| Небо sky-блока | `shaders/core/narutoaddon_sky.*`, `client/sky/SkyBlockSky.java`, `client/renderer/SkyBlockRenderer.java` | `POSITION`-шейдер, сэмплит off-screen небо по проекции | нет нормалей, времени суток и облачной параллакс-логики |

Всё остальное нарисовано обычными `RenderType`, текстурами, `energySwirl` и ванильными
частицами. `ModeAuraLayer` уже знает про Iris/OptiFine (`ShaderCompat`) и под шейдерпаком
переключается на «безопасный» путь — но как раз этот путь и выглядит беднее всего.

---

## 1. Техническая база 1.20.1: куда что кладётся

### 1.1. Core-шейдеры (геометрия мира и сущностей)

```
src/main/resources/assets/narutoaddon/shaders/core/<name>.json
src/main/resources/assets/narutoaddon/shaders/core/<name>.vsh
src/main/resources/assets/narutoaddon/shaders/core/<name>.fsh
```

* Регистрация — `RegisterShadersEvent` на MOD-шине, как в
  `client/NarutoClientRenderers#registerShaders`:
  `new ShaderInstance(event.getResourceProvider(), new ResourceLocation("narutoaddon", "<name>"), format)`,
  затем `event.registerShader(...)`. Если файла нет — ловим `IOException` и оставляем `null`
  (текущее поведение `KamuiVortexRenderer` и `SkyBlockSky`).
* Для рисования нужен свой `RenderType` с `RenderStateShard.ShaderStateShard(() -> shader)`.
  Шаблон уже есть в `SkyBlockSky#createRenderType`. Ловушка 1.20.1: готовые константы
  прозрачности/лайтмапы (`RenderStateShard.ADDITIVE_TRANSPARENCY`, `LIGHTMAP`, `NO_CULL`)
  объявлены `protected` и из нашего пакета не видны — собирать свои шарды через публичные
  конструкторы (`new RenderStateShard.TransparencyStateShard(...)`,
  `new RenderStateShard.LightmapStateShard(true)` и т.п.) или брать эквиваленты из
  публичных фабрик `RenderType`.
* Вершинный формат обязан совпадать с тем, что пишет `VertexConsumer`. Для модели игрока —
  `DefaultVertexFormat.NEW_ENTITY`; для спрайта/квада — `POSITION_TEX`; для линий/точек —
  `POSITION_COLOR`.
* Ванильные имена (`ModelViewMat`, `ProjMat`, `ColorModulator`, `Light0_Direction`) уже есть
  полями `ShaderInstance` и заполняются ванильным пайплайном на мировом проходе; `GameTime`
  выставляет `LevelRenderer`, а `ScreenSize` при необходимости ставим сами. Свои (`Time`,
  `Intensity`, `RimPower`, …) объявляются в JSON и обновляются через
  `shader.safeGetUniform("Time").set(...)` **до** `drawWithShader`/`endBatch` (в 1.20.1
  `Uniform.upload()` вызывается в `apply()`).
* Внимание к батчингу: `MultiBufferSource` копит вершины разных сущностей в один буфер, а
  uniform — глобальный на draw call. Нельзя выставить `Time`/цвет одного клона и ждать, что
  так нарисуется только он. Варианты: (а) цвет и фазу класть в вершинные каналы
  (`Color`, свободный `UV2` при fullbright), (б) `buffer.endBatch()` на каждую сущность,
  (в) рисовать эффект вне батча (`Tesselator`/`BufferBuilder` + `BufferUploader.drawWithShader`).
  Для аур лучше (а), для единичных снарядов хватает (в).

### 1.2. Пост-эффекты (экран)

```
src/main/resources/assets/narutoaddon/shaders/post/<chain>.json
src/main/resources/assets/narutoaddon/shaders/program/<program>.json
src/main/resources/assets/narutoaddon/shaders/program/<program>.vsh
src/main/resources/assets/narutoaddon/shaders/program/<program>.fsh
```

Это важное отличие от многих гайдов: в 1.20.1 пост-пасс ищет программу по пути
`shaders/program/<path>.json` (`EffectInstance`), а не `shaders/core/`. В `post/<chain>.json`
имя пасса указывается с namespace: `"name": "narutoaddon:byakugan_grade"`. Внутри
`shaders/program/byakugan_grade.json` — `"vertex": "narutoaddon:post/byakugan_grade"`,
`"fragment": "narutoaddon:post/byakugan_grade"`, сами `.vsh/.fsh` лежат в
`shaders/program/post/byakugan_grade.*`.

Автоматические uniform-ы пост-пасса: `DiffuseSampler`, `InSize`, `OutSize`, `Time`,
`ScreenSize`, `ProjMat`. Свои статические значения можно задать в `"uniforms"` пасса.

Ограничения, которые определяют архитектуру:

* **На камере может быть только одна цепочка** (`GameRenderer.postEffect`). Ванильные
  эффекты мобов (`creeper`, `spider`) тоже её занимают. Значит все «зрения» и «режимы»
  должны складываться в **одну** цепочку, а не грузиться по очереди.
* У `PostChain` нет публичного доступа к пассам, поэтому динамические uniform-ы
  (сила эффекта, номер режима, зум) через ванильный `loadEffect` не выставить. Либо
  собирать `PostChain` вручную (`addPass` возвращает `PostPass`, его `getEffect()` доступен),
  либо рисовать fullscreen-квад своим `ShaderInstance`, как уже делает `KamuiVortexRenderer`.
* Перезагрузка ресурсов `F3+T` закрывает и обнуляет `postEffect`; менеджер обязан проверять
  идентичность, как это уже делает `ByakuganPostEffect`.

### 1.3. Iris / OptiFine

`client/renderer/ShaderCompat` уже отвечает на два вопроса: включён ли шейдерпак и не идёт ли
shadow-pass. Правила для новых шейдеров:

* core-шейдер, нарисованный под паком, может быть заменён пайплайном пака или отрисован в
  shadow map — обязателен «безопасный» fallback на обычные `RenderType` (как у ауры).
* пост-эффект под Iris может быть проигнорирован или перезаписан; при `shadersActive()`
  лучше не грузить свою цепочку, а оставлять ванильную картинку.
* всё это должно быть отключаемо в конфиге, чтобы игрок с паком не терял FPS и не видел
  двойной эффект.

---

## 2. Архитектура, которую стоит завести до первого эффекта

Сейчас каждый эффект будет повторять одну и ту же обвязку. Предлагаю четыре небольших класса
в `client/shader/` (все — `Dist.CLIENT`, на сервере не грузятся):

| Класс | Ответственность |
| --- | --- |
| `AddonShaders` | единая регистрация всех `ShaderInstance` в `RegisterShadersEvent`; `null` при ошибке, лог один раз |
| `ShaderRenderTypes` | фабрики `RenderType` для ауры, сферы, диска, молний; каждая умеет отдавать «безопасную» версию без своего шейдера |
| `FullscreenPass` | вынести из `KamuiVortexRenderer` копирование экрана, `TextureTarget`, квад, сохранение/восстановление `RenderSystem`-состояния; один общий пул таргетов |
| `VisionEffectManager` | единственный владелец `GameRenderer`-цепочки: приоритеты (гендзюцу > Бьякуган > Шаринган > врата), плавные fade in/out, восстановление после reload, один общий `shinobi_vision` chain |

Плюс общий набор uniform-ов, чтобы шейдеры были единообразны:

```
Time        float   — секунды, с partialTick
Intensity   float   — 0..1, общий множитель силы
Mode        int     — 0 = нет эффекта, дальше по режимам
Color       vec3    — основной цвет эффекта
Center      vec2    — экранный центр (0..1), для локальных искажений
Radius      float   — радиус локального эффекта в долях экрана
```

Это не «архитектура ради архитектуры»: без единого менеджера два эффекта (например, Бьякуган
и гендзюцу) будут выгружать друг друга каждый тик, а без общего `FullscreenPass` третий
рендерер скопирует экран ещё раз и добавит лишний `glCopyTexSubImage`.

---

## 3. Предложения: тело, ауры, режимы

### A1. `mode_aura` — своя аура вместо `energySwirl` (P0)

**Сейчас.** `ModeAuraLayer` рисует три прохода: база `entityTranslucentEmissive`, плазма
`RenderType.energySwirl` и гало `energySwirl`. Под Iris это как раз то, что «мерцает», поэтому
`ShaderCompat` откатывает ауру на два статических прохода — и режимы теряют движение.

**Что даёт шейдер.** Одна геометрия тела, но:

* fresnel-обводка по силуэту (`dot(normal, viewDir)`), а не равномерная плёнка;
* 3D-шум, текущий по поверхности, с разной скоростью для разных режимов;
* «жгуты» чакры: полосы, бегущие от центра тела к конечностям (по `UV0` + мировому шуму);
* мягкое дыхание яркости без изменения альфы;
* отдельный цвет ядра и обводки (например, у Врат — жёлтое ядро и красная кромка).

**Где.** `shaders/core/mode_aura.*`; `ShaderRenderTypes.modeAura()`; замена трёх проходов в
`ModeAuraLayer.drawShell`, fallback-ветка `drawShaderSafe` остаётся как есть.

**Uniforms.** `Time`, `Pulse`, `RimPower`, `NoiseScale`, `FlowSpeed`, `CoreColor`,
`EdgeColor`. Цвет и альфу по-прежнему отдаём вершинным цветом (`ModeAura`), чтобы клоны
рисовались одним батчем; фазу каждого клона можно упаковать в `UV2` (аура всё равно
fullbright) или рисовать клон отдельным `endBatch`.

**Данные.** Уже есть: `ModeAura` (22 кода, цвет, `pulse`, `speed`), `ClientAuraCodes`,
`CloneModeAuraLayer`. Новых пакетов не нужно.

**Риск.** Средний: нужно точно совпасть с `NEW_ENTITY`, не потерять `lightmap`/`overlay` и
корректно вести себя при `ShaderCompat.renderingShadowPass()` (там по-прежнему `return`).

### A2. `susanoo_shell` — Сусаноо как отдельная оболочка (P2)

**Сейчас.** Сусаноо — это та же аура с синим/чёрным оттенком и `scale 1.045`; рёбер, костяной
структуры и «внутреннего» свечения нет.

**Что даёт.** Второй вариант того же core-шейдера с `Mode = SUSANOO`: ребра по нормалям
(полосы `abs(normal.x)`, `abs(normal.y)`), тёмное ядро, яркая кромка, медленные руны,
плывущие по поверхности. Для `SUSANOO_KAGUTSUCHI` — почти чёрное тело с фиолетово-красной
кромкой, без самосвечения ядра.

**Где.** Тот же `mode_aura` с веткой по uniform `Mode` (дешевле отдельного шейдера),
`ModeAuraLayer` + `ModeAura.SUSANOO`.

**Риск.** Низкий, если не добавлять настоящую геометрию рёбер: это остаётся оболочкой тела.

### A3. `sage_marks` / `curse_marks` — рисунок на коже (P2)

**Сейчас.** Режим Мудреца и печати — только цветная аура.

**Что даёт.** Медленно расползающиеся «метки» по UV модели (pigmentation) — тёмные/золотые
пятна, усиливающиеся к 100% сенин-заряда. Это не аура, а слой поверх кожи, поэтому
рисуется отдельным `RenderLayer` с `POSITION_TEX`/`NEW_ENTITY` и текстурой-маской.

**Данные.** `ninjaData.isSageMode()`, шкала сенин (`SeninGUI`), `CurseSealOne/TwoAbility`.

**Риск.** Средний: нужна маска под развёртку `PlayerModel` (или процедурный шум по UV —
дешевле, но менее «нарочно»).

---

## 4. Предложения: снаряды и техники

### B1. `chakra_sphere` — Расенган, сферы чакры, Чибакa (P0)

**Сейчас.** Расенган — частицы вокруг руки; `ChakraOrbEntity` и `TailedBallEntity` —
UV-сфера с текстурой бетона/свечения (`TruthSeekerOrbModel`), `Rasenshuriken` — уменьшенная
модель сюрикена, растянутая в 5 раз.

**Что даёт шейдер.** Одна сфера, но:

* яркое ядро + fresnel-кромка, чтобы шар читался как свет, а не как шар;
* две-три спиральные полосы, вращающиеся с разной скоростью (Расенган/Расенсюрикен);
* для `TailedBall` — «поглощающая» чёрная сфера: ядро чёрное, кромка тонкая фиолетовая,
  UV вокруг слегка искажается (fake refraction);
* для Тенсейгана — бирюзовое ядро и пульсирующее гало.

**Где.** `shaders/core/chakra_sphere.*`; новый `ShaderRenderTypes.chakraSphere()`; правки в
`ChakraOrbRenderer`, `TailedBallRenderer`, `RasenganJutsuAbility`/`RasenshurikenJutsuRenderer`.
Для Расенсюрикена лучше отдельный диск-квад с шейдером `wind_disc` (B2), а не растянутая
иконка предмета.

**Важно.** `TruthSeekerOrbModel` пишет нормаль `(0,1,0)` для всех вершин — с такой нормалью
fresnel не работает. Перед шейдером нужно либо считать нормаль как `normalize(position -
center)` в самом шейдере (проще всего, позиция уже есть), либо починить модель.

**Uniforms.** `Time`, `Spin`, `CoreColor`, `RimColor`, `NoiseScale`, `Absorb` (0..1),
`Radius` (для мягкой кромки).

### B2. `wind_disc` — Расенсюрикен и воздушные лезвия (P1)

**Сейчас.** Расенсюрикен — предмет-сюрикен, `TravellingArcRenderer` вообще пустой (всё
частицы).

**Что даёт.** Плоский диск с радиальными лезвиями: альфа-маска по углу, вращение, размытие
по касательной, тонкая яркая кромка. Для `TravellingArc` — серп, летящий по дуге.

**Где.** `shaders/core/wind_disc.*`, `ShaderRenderTypes.windDisc()`; новый квад-рендерер
вместо `ItemRenderer` в `RasenshurikenJutsuRenderer`.

**Uniforms.** `Time`, `Spin`, `BladeCount`, `Color`, `Softness`.

### B3. `black_flame` — Аматерасу и Кагуцучи (P1)

**Сейчас.** `AmaterasuAbility` сыплет `SOUL_FIRE_FLAME` + `LARGE_SMOKE`; чёрного пламени как
объекта нет.

**Что даёт.** Бильборд/сфера с шейдером: чёрное ядро, тонкая оранжево-красная кромка,
шумовая деформация UV, «жара» — лёгкое искажение пространства вокруг (в пост-пассе или
через вершинное смещение). Читается как «огонь, который не светит», в отличие от обычного
пламени.

**Где.** `shaders/core/black_flame.*`; новый слой/сущность у `AmaterasuAbility`; пост-«жара»
опционально в `shockwave` (C7).

### B4. `lightning_arc` — Молния, Режим Молнии, Кирин (P1)

**Сейчас.** `LightningModeAbility` — аура + частицы; `KirinAbility` ставит настоящий
ванильный `LightningBolt` (это осознанное решение: он жжёт, заряжает крипера, бьёт в
громоотвод).

**Что даёт.** Процедурные ветвящиеся разряды: несколько синусоидальных смещений по длине
сегмента, случайный «перескок» каждые N миллисекунд, аддитивное свечение. Один шейдер на
ленту/цилиндр; можно рисовать вокруг тела, между рукой и целью. Для Кирина это **не**
замена ванильной молнии, а стилизованная обёртка/трейл поверх неё — поведение остаётся
ванильным.

**Где.** `shaders/core/lightning_arc.*`; рисование в `RenderLevelStageEvent.AFTER_ENTITIES`
или в рендерере сущности; данные — `LightningModeAbility`, `KirinAbility`.

**Uniforms.** `Time`, `Seed`, `Branch`, `Thickness`, `Color`, `End` (позиция цели в world-space).

**Риск.** Средний: геометрия ленты и корректная ориентация к камере.

### B5. `chibaku_dust` — пыль и гравитация Чибаку Тенсэй (P1)

**Сейчас.** `ChibakuTenseiRenderer` — воксельный шар из настоящих блоков; очень атмосферно,
но вокруг нет гравитационного свечения и пыли.

**Что даёт.** Дешёвый вариант без пост-обработки: аддитивные кольца/спирали пыли, летящие к
центру, и лёгкое искажение пространства вокруг шара через `black_flame`-подобный шейдер.
Дорогой вариант — `chibaku_lens` (C8), гравитационная линза в пост-пассе.

**Где.** `shaders/core/chibaku_dust.*`, рисование в `ChibakuTenseiRenderer` или
`RenderLevelStageEvent.AFTER_PARTICLES`; uniforms с центром и радиусом шара.

---

## 5. Предложения: экранные эффекты (`VisionEffectManager`)

Все они должны жить в **одной** цепочке `shinobi_vision`, иначе начнут выгружать друг друга.
Идея: цепочка из 3–4 пассов, каждый пасс смотрит на свой `Weight` uniform; при `Weight = 0`
пасс делает `texture(DiffuseSampler, uv)` и стоит почти ничего.

### C1. `byakugan_grade` — заменить ванильный `color_convolve` (P0)

**Сейчас.** `byakugan.json` — только цветовая матрица. Нет радиального затемнения, нет
подсветки контуров, нет реакции на зум.

**Что даёт.** Один пасс: холодный сине-зелёный грейд + десатурация к периферии +
радиальный вигнет + очень слабая пульсация «вен» + опционально edge-detect по яркости
(контуры предметов и существ на дистанции) + параметр `Zoom` (сила эффекта растёт при
дальнем зрении из `ClientFarsightHandler`).

**Где.** `shaders/post/byakugan.json` переписать на `narutoaddon:byakugan_grade`,
`shaders/program/post/byakugan_grade.*`; `ByakuganPostEffect` либо остаётся отдельным
владельцем, либо переезжает в `VisionEffectManager`.

**Почему P0.** Это дешёвый и самый заметный апгрейд: игрок видит разницу сразу, а код уже
готов — нужно только заменить pass и добавить 2–3 uniform-а.

### C2. `sharingan_grade` — красное зрение (P1)

**Сейчас.** `SharinganGUI` — панель с HP/эффектами; экран не меняется.

**Что даёт.** Красный вигнет, лёгкая десатурация по краям, пульс в такт «томоэ» (медленный
`sin(Time)`), подсветка цели под прицелом (по `crosshairPickEntity`) — либо через
дополнительный пасс с `Center`, либо через `RenderType`-glint на сущности. Глубинный
edge-detect по всему экрану, чтобы подсветить всех живых, — это уже P2: нужен depth-таргет
и аккуратная работа с прозрачностью.

**Где.** `VisionEffectManager` + `shaders/program/post/sharingan_grade.*`; данные —
`SharinganAbility.isActive`, `fade` из `SharinganGUI`.

### C3. `genjutsu_warp` — искажение реальности (P1)

**Сейчас.** `ClientGenjutsu` показывает только имя и таймер жертвы заклинателю; сама жертва
получает от `GenjutsuEvents` `DARKNESS` и `CONFUSION` (и иногда `BLINDNESS`), но своего
экранного эффекта у неё нет.

**Что даёт.** Волновое искажение UV, хроматическая аберрация, «двоение» картинки, тёмный
вигнет; сила спадает вместе с оставшимися тиками. Идеально для гендзюцу: жертва видит, что
мир «плывёт».

**Предусловие.** Сейчас длительность иллюзии знает только заклинатель (`GenjutsuBroadcast`
идёт ему). Чтобы эффект видел victim, нужен отдельный S2C-пакет (или запись в
`NinjaData`, которая синкается жертве) — это уже не только клиентская правка.

**Где.** `ClientGenjutsu` + `VisionEffectManager` + `shaders/program/post/genjutsu_warp.*`;
`Intensity` из оставшихся тиков.

### C4. `eight_gates` — врата как давление (P1)

**Сейчас.** Врата — только аура (цвет меняется по количеству открытых) и строка в HUD.

**Что даёт.** С ростом числа врат: красный вигнет по краям, пульс в ритме сердца,
лёгкие «спидлайны» по направлению движения, хроматическая аберрация на 7–8 вратах.
Это превращает цифру в ощущение.

**Где.** `VisionEffectManager`, uniforms `Mode = GATES`, `Intensity` от `ninjaData.getGateCount()`;
данные уже синкаются для ауры.

### C5. `sage_grade` — тёплый мир Мудреца (P2)

**Сейчас.** Режим Мудреца — золотая аура и HUD сенин.

**Что даёт.** Мягкий тёплый грейд, лёгкое свечение по краям, «пыльца» природы в воздухе
(пост-шум или частицы), усиление к полной шкале сенин. Дёшево и хорошо сочетается с
медитацией.

### C6. `kamui_void` — измерение Камуи (P2)

**Сейчас.** `KamuiChunkGenerator` и JSON измерения дают пустоту/туман; небо рисует
`client/sky/KamuiSkyEffects` — почти чёрный сине-бирюзовый градиентный куб с подходящим
туманом и медленно дрейфующей дымкой, а `client/sky/KamuiAmbientParticles` изредка
подкидывает чёрные партиклы `narutoaddon:kamui_mote`.

**Что даёт.** Свой skybox-шейдер: серо-белая бесконечность с медленно ползущими
«трещинами» и вихрем вдалеке; цвет тумана и `FogStart/FogEnd` подгоняются под shader.
Можно сделать как `DimensionSpecialEffects` (Forge) или как core-шейдер на большой
инвертированной сфере.

**Где.** `client/sky/` + `shaders/core/kamui_void.*`; альтернатива — `post`-пасс только для
этого измерения (проще, но дешевле по эффекту).

### C7. `shockwave` — ударная волна (P1)

**Сейчас.** Взрывы — ванильные частицы и звук; экран не реагирует.

**Что даёт.** На 0.3–0.6 с: радиальное искажение UV от точки взрыва, лёгкий radial blur,
хроматическая аберрация, быстрое затухание. Для `TailedBallEntity`, `ChibakuTenseiEntity`,
`PaperBomb`, `ExplosiveKunai`. Сила зависит от радиуса/заряда.

**Где.** `VisionEffectManager` + `shaders/program/post/shockwave.*`; событие взрыва уже есть
в `events/ExplosionEvents`, нужно передать в клиентский менеджер экранную точку (`Center`)
и радиус.

**Риск.** Средний: не должно срабатывать на каждый чих и не должно конфликтовать с
ванильным `ScreenEffectRenderer` (огонь/вода).

### C8. `chibaku_lens` — гравитационная линза (P2)

**Сейчас.** Шар из блоков, но пространство вокруг не «прогибается».

**Что даёт.** Локальный пост-пасс с `Center`/`Radius`: экран вокруг шара сжимается к
центру и темнеет, по краю — тонкое кольцо. Очень «Наруто» и переиспользует
`FullscreenPass`.

**Где.** `ChibakuTenseiRenderer` проецирует центр шара в экранные координаты →
`VisionEffectManager` → `shaders/program/post/chibaku_lens.*`.

### C9. `phase_veil` — Камуи-фаза (P2)

**Сейчас.** `PhasingBodyRenderMixin` делает тело полупрозрачным (ванильный ghost-путь),
`PhasingFogMixin`/`PhasingLevelRenderMixin` правят туман и culling.

**Что даёт.** Тонкая сине-серая вуаль по краям экрана + едва заметное искажение, пока
локальный игрок в фазе; тело — мерцающая дымка вместо ровных 15% альфы. Самый дешёвый
вариант — только пост-вигнет; дорогой — шейдер тела с шумовым растворением.

**Где.** `ClientPhasing` + `VisionEffectManager` + `shaders/program/post/phase_veil.*`
(и опционально core-шейдер для тела).

### C10. `sensing_pulse` / `senrigan_scan` (P2)

**Сейчас.** `SensingEspRenderer`, `OreSenseRenderer`, `SenriganThreatOverlay` рисуют
геометрию и иконки поверх мира.

**Что даёт.** Экранный «радарный» импульс: расходящееся кольцо от игрока при активации,
скан-линии, лёгкий синий грейд на время сенсорики. Дёшево и хорошо читается.

---

## 6. Предложения: мир, блоки, HUD, предметы

### D1. `sky_block` — оживить небо в блоке (P2)

**Сейчас.** `SkyBlockSky` один раз за кадр рисует ванильное небо в текстуру и проецирует.
Шейдер — только `POSITION`.

**Что даёт.** Добавить `UV`, нормаль и `Time`-uniform: мягкое затемнение к краям «окна»,
лёгкий сдвиг выборки в зависимости от угла взгляда (псевдо-параллакс облаков), тонкая
цветовая подстройка под время суток. Не революция, но блок перестаёт выглядеть плоской
картинкой.

**Где.** `shaders/core/narutoaddon_sky.*` + `SkyBlockSky`/`SkyBlockRenderer`.

### E1. `chakra_bar_flow` — жидкость в полосках (P2)

**Сейчас.** `ChakraAndStaminaGUI` рисует текстуру бара и цвет.

**Что даёт.** Анимированное течение чакры внутри заполненной части: две синусоиды, бегущие
по X, яркая кромка на границе заполнения, лёгкое свечение при низком запасе. Для GUI нужен
свой `RenderType` с `POSITION_TEX_COLOR`; сложность в том, что GUI-батчинг и шейдеры
ведут себя иначе, чем мир, и часть модов переопределяет GUI-пайплайн.

**Где.** `shaders/core/chakra_bar.*`, `ShaderRenderTypes.guiBar()`, `ChakraAndStaminaGUI`.

**Риск.** Средний: GUI — самое хрупкое место для кастомных `RenderType`. Начинать стоит не
с него.

### E2. `legendary_glint` — свечение легендарного оружия (P2)

**Сейчас.** Оружие (Самехада, Кусанаги, Хирамекари и т.д.) — обычные предметы; глайнт
ванильный или отсутствует.

**Что даёт.** Свой glint-шейдер: медленные руны/чакра-полосы по предмету, цвет зависит от
меча; для Самехады — «дышащая» тёмно-синяя пленка. Рисуется как дополнительный слой поверх
модели предмета (`RenderType` с `GLINT`-подобным состоянием; в
`client/SenriganThreatOverlay` уже есть пример сборки glint-типа).

**Где.** `shaders/core/legendary_glint.*`, `client/renderer/` + `item/weapons/`.

### E3. `skill_tree_glow` — связи дерева (P3)

**Сейчас.** `SkillTreeScreen` рисует линии и узлы обычным GUI.

**Что даёт.** Пульсирующие «потоки чакры» по открытым связям, плавное свечение доступных
узлов. Приятно, но это GUI-шейдер и самая низкая отдача на вложенные усилия — оставить на
потом.

---

## 7. Приоритеты и порядок внедрения

| Волна | Что | Зачем именно сейчас |
| --- | --- | --- |
| 0 | `AddonShaders`, `ShaderRenderTypes`, `FullscreenPass`, `VisionEffectManager` | без общей обвязки каждый следующий эффект дороже и конфликтует с предыдущим |
| 1 | A1 `mode_aura`, B1 `chakra_sphere`, C1 `byakugan_grade` | три самых заметных визуальных слоя: тело, снаряды, зрение; код-основа уже есть |
| 2 | B2 `wind_disc`, B3 `black_flame`, C3 `genjutsu_warp`, C4 `eight_gates`, C7 `shockwave` | боевые «вау»-моменты; гендзюцу требует пакета жертве |
| 3 | A2 `susanoo_shell`, C2 `sharingan_grade`, C8 `chibaku_lens`, C9 `phase_veil` | углубление конкретных режимов |
| 4 | A3 `sage_marks`, C5 `sage_grade`, C6 `kamui_void`, C10 `sensing_pulse` | атмосфера и редкие механики |
| 5 | D1 `sky_block`, E1 `chakra_bar_flow`, E2 `legendary_glint`, E3 `skill_tree_glow` | полировка и GUI; риск выше отдачи |

Критерий готовности волны: `compileJava --offline` зелёный, в дев-клиенте шейдер грузится
без `Could not load ...` в `run/logs/latest.log`, эффект выключается конфигом, при
включённом/выключенном шейдерпаке картинка не ломается.

---

## 8. Конфиг: что добавить в `NarutoConfig.CLIENT`

Предлагаемые ключи (все — клиентские, с дефолтом `true`, кроме тяжёлых). Структура ниже
условная: в `NarutoConfig` это будет `configBuilder.push(CLIENT).push("visuals")`, а не
отдельный TOML-файл.

```toml
[client.visuals]
  modeAuraShader = true          # A1/A2: свой шейдер ауры; false — старый energySwirl
  chakraSphereShader = true      # B1: сферы чакры/Расенган
  blackFlameShader = true        # B3
  visionEffects = true           # C1–C5, C9: мастер-выключатель пост-эффектов
  byakuganGrade = true           # C1 (уже есть byakuganScreenFx — переиспользовать)
  sharinganGrade = true          # C2
  genjutsuWarp = true            # C3
  eightGatesVignette = true      # C4
  shockwave = true               # C7
  chibakuLens = false            # C8: по умолчанию выкл., дорого
  postEffectQuality = 2          # 0 = выкл., 1 = половина разрешения, 2 = полное
```

Важно: `kamuiVortexEnabled` остаётся отдельным — вихрь Камуи рисуется своим путём и не
должен зависеть от `visionEffects`.

---

## 9. Производительность и совместимость

| Эффект | Ориентир по стоимости | Что удешевляет |
| --- | --- | --- |
| core-шейдер ауры | 3 прохода модели, единицы тысяч вершин на игрока | рисовать только при `ModeAura != null`; под паком — старый путь |
| `chakra_sphere` | одна сфера 8×12 квадов | не менять `TextureTarget` каждый кадр |
| пост-грейд | 1 fullscreen-пасс | половина разрешения (`postEffectQuality = 1`) почти неотличима на мягком грейде |
| искажение/линза | 1 пасс + 1–2 выборки текстуры | `Radius`/`Center`, ранний `if (dist > radius) return tex;` |
| `shockwave` | 1 пасс 0.3–0.6 с | не запускать на мелкие взрывы, ограничить одной волной за тик |
| `kamui_swirl` | уже есть, chained passes | не трогаем, только выносим общий код |

Правила, которые лучше не нарушать:

1. Не создавать `TextureTarget` каждый кадр — только при смене размера окна (как
   `KamuiVortexRenderer`/`SkyBlockSky`).
2. Не грузить пост-цепочку в тике при открытом меню — `ByakuganPostEffect` уже это делает
   и объясняет почему.
3. Всегда сохранять и восстанавливать `RenderSystem`-состояние (`getShader`, blend, depth),
   как в `KamuiVortexRenderer`.
4. Под Iris shadow-pass не рисовать прозрачные ауры (`ShaderCompat.renderingShadowPass()`).
5. При `ShaderCompat.shadersActive()` не включать свои пост-эффекты и оставлять «безопасные»
   `RenderType`; иначе пак и мод будут спорить за один экран.

---

## 10. Проверка

* `.\gradlew.bat compileJava --offline` (JDK 17), полная сборка — отдельным терминалом,
  как требует `AGENTS.md`.
* `run/logs/latest.log`: нет `Could not load the ... shader`, нет `GL_INVALID_*`, нет
  спама `Failed to load shader`.
* `F3+T` (перезагрузка ресурсов) при открытом Бьякугане: грейд возвращается, цепочка не
  теряется.
* Смена измерения/ресайз окна/выход в меню: нет «залипшего» эффекта и лишних таргетов.
* Шейдерпак Iris/Oculus включён и выключен: аура не мерцает, пост-эффекты либо работают,
  либо корректно отключены.
* `/naruto debug` и `verify_all.py` — перед сдачей.

---

## 11. Открытые вопросы к владельцу

1. Насколько «кинематографичными» могут быть экранные эффекты? Постоянный вигнет на
   Вратах/Бьякугане — это красиво, но некоторые игроки отключают такие вещи; нужен ли
   отдельный мастер-выключатель по умолчанию.
2. Нужен ли `genjutsu_warp` жертве (потребует S2C-пакет и синка длительности), или
   достаточно эффекта заклинателю?
3. Приоритет: сначала «тело и снаряды» (A/B) или «зрения» (C)? По трудозатратам A1+B1+C1
   дают максимум изменений за минимум кода.
4. Есть ли требования к стилю: ближе к аниме (ярко, контрастно, speedlines) или к
   «ванильному плюсу» (сдержанно, без вигнетов)?
