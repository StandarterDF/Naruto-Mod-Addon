# Исследование: NAMHS Naruto Mod 0.1 (сторонний мод, только изучение)

Дата: 07.12.2026. Источник: `tmp/namhs_naruto_mod-0.1.jar` (278 МБ, 31 672 записи).
Распакованный код: `tmp/namhs_src/` (Vineflower), шейдеры: `tmp/namhs_extract/shaders/`.
Классов: 10 430 (`com/namhs/naruto/...`), миксинов: 95 (38 common + 57 client), фрагментных шейдеров: 57.

> **Юридическая рамка (прочитать до любых выводов).**
> Мод распространяется как **All Rights Reserved** (`META-INF/namhs-licenses/LICENSE.txt`, `mods.toml`,
> `credits`), плюс в jar лежит `META-INF/AI_NOTICE_NAMHS.md` — прямое требование к ИИ-агентам **не
> копировать, не портировать, не переписывать и не переиспользовать** код и ресурсы без письменного
> разрешения автора (Javi185 / PlayGamesJavi185). Шейдеры (`assets/namhs_naruto/shaders/**`) — такие же
> защищённые файлы, а не «просто GLSL».
> Поэтому ниже **нет** ни фрагментов кода, готового к вставке, ни переносимых файлов: только описание
> механик и инженерных приёмов «как это устроено», чтобы реализовать своё. Это совпадает с правилом
> `AGENTS.md` («чужую сборку можно изучать как ориентир, копировать — нельзя»).

---

## 1. Что это за мод

| Параметр | Значение |
| --- | --- |
| modId / версия | `namhs_naruto` / `0.1` |
| Платформа | Forge 47.x, MC 1.20.1, Java 17 |
| Единственная жёсткая зависимость | GeckoLib 4+ (модели/анимации), остальное — своё |
| Автор | Javi185 (PlayGamesJavi185), 2025–2026 |
| Язык кода/комментариев | испанский (имена классов — английские) |
| AT | 3 поля: `LivingEntity#lastHurt`, `Player#hurtDir`, `BlockBehaviour#properties` |
| Размер | 10 430 классов, 18 085 файлов ассетов, 2 552 файла данных |

Идея мода — «единая Naruto-RPG платформа»: техники как данные + собственный движок эффектов,
радиальное колесо техник с наборами, прогрессия по статам, NPC-шиноби, поселения, режимы/трансформации.

### Карта пакетов (верхний уровень, по числу записей)

| Пакет | ~классов | Что внутри |
| --- | --- | --- |
| `content/` | 5 019 | портированный контент: `jutsu_fx` (3 377), `ninjutsu`, `elemental`, `fuinjutsu`, `doton`, `kinjutsu`, `effect`, `shinobi`, `terrainfx` |
| `ninja/` | 2 580 | `npc` (601), `sealed` (187, бидзю), `medical` (153), `journey` (138), `settlement` (129), `stat` (81), `training`, `mode`, `uchiha`, `susanoo`, `kamui`, `card` (удостоверение шиноби), `team`, `defeat` |
| `client/` | 1 776 | `visual` (224), `hud` (67), `jutsu` (37 — колесо), `anim` (27 — свой движок поз), `genjutsu` (76), `kamui`, `bijuu`, `particle/nuclear` |
| `engine/` | 486 | ядро техник: `TechniqueEngine/Session/Cast/Behavior/Params`, `JutsuBlast/Cone/Ray/Terrain/Clash/Dispel/...`, `technique/*` (порты 1.7.10-техник) |
| `jutsu/` | 146 | `JutsuEntry` (модель техники), `JutsuScaling*`, наборы, `variant/*` |
| `network/wheel/` | 151 | сеть колеса: 130+ пакетов C2S/S2C, `LargePayloadCodec/Transport` |
| `mixin/` | 101 | 95 миксинов + `NamhsMixinConfigPlugin` + `MixinDependencyGuard` |
| `api/` | 78 | публичный фасад: `NamhsJutsuSetAPI`, `NamhsCloneAPI`, `NamhsKamuiAPI`, `NamhsMedicalAPI` и т.д. |
| `recolor/` | 142 | перекраска ванильных партиклов и текстур в рантайме |
| `item/`, `block/`, `entity/` | 65 / 187 / 37 | предметы, блоки, сущности |
| `worldgen/`, `registry/`, `command/`, `effect/`, `particle/` | 27 / 26 / 45 / 19 / 13 | — |

Данные (`data/namhs_naruto/`): 820 лут-таблиц, 568 рецептов, 364 типа урона, 299 записей
`survival_work`, 126 тегов, 86 worldgen, 70 advancements, 29 структур, 24 `settlement_blueprints`,
7 `aura_presets`, 3 `npc_personality`. Часть систем (NPC, пресеты ауры, пассивы, гиды) — датапак-реестры,
а не код.

---

## 2. Самое ценное: скринспейс-фреймворк эффектов

Это то, чего у нас нет вообще. Архитектура (`content/jutsu_fx/client/`):

```
FxStage (RenderLevelStageEvent + ClientTick)
  ├─ VIEW: матрица вида, снятая на стадии AFTER_SKY
  ├─ SceneCopy: копия цвета и глубины главного фреймбуфера (glBlitFramebuffer)
  ├─ FxDraw: единая точка GL-состояния, fullscreen-квад и billboard-квад
  ├─ *Batch (FireBatch, DistortionBatch): накопить геометрию → один вызов
  └─ per-entity Fx (OrbitalFx, RiftFx, MeteorFx, TsunamiFx, StormFx, ShellFx, BarrageFx,
                    GlaciationFx, IcePillarFx) — регистрируются по классу сущности
```

**Порядок стадий, который у них работает:**

| Стадия `RenderLevelStageEvent` | Действие |
| --- | --- |
| `AFTER_SKY` | сохранить `PoseStack.last().pose()` — «view» |
| `AFTER_ENTITIES` | debris/обломки (обычная геометрия) |
| `AFTER_LEVEL` (или `AFTER_BLOCK_ENTITIES` при fabulous) | весь экранный слой |

Порядок проходов внутри экранного слоя: `surface` (ray-march объёмы) → `glow` (аддитивная
геометрия через общий `VertexConsumer`) → `distortion` (искажение кадра) → `sky` → `fire`
(объёмный огонь) → `volume`. Каждый проход опционален: если шейдер не загрузился или в конфиге
выключен — эффект просто не рисуется, без падения.

**Как получается «копия мира» для искажений/преломления (SceneCopy):**

* ленивый `TextureTarget(width, height, useDepth=true, …)`, пересоздаётся при смене размера;
* `glBindFramebuffer(READ/DRAW)` + `glBlitFrameBuffer(..., COLOR_BUFFER_BIT)` и отдельно
  `DEPTH_BUFFER_BIT` из главного фреймбуфера;
* шейдеру отдаются как `Sampler0` (цвет) и `Sampler1` (глубина), затем рисуется квад.

**Как рисуется квад (`FxDraw`):**

* `ModelView` сбрасывается в identity, `ProjMat` — текущий, вершины задаются в **view space**;
* «fullscreen» — квад 1.8×1.8 на `z=-0.3` (дешевле, чем считать экранные координаты);
* если объект далеко — вместо полного экрана строится billboard-квад, вписанный в конус
  (`tan(asin(extent/distance))`), а если ближе `extent*1.15` — снова полный экран;
* проверка `isPerspective()` (по `ProjMat.m23 ≈ -1`) — иначе эффект ломает ортокамеру (инвентарь, GUI);
* блендинг тремя режимами: `ONE/ONE` (аддитив), `ONE/ONE_MINUS_SRC_ALPHA` (premultiplied),
  `SRC_ALPHA/ONE_MINUS_SRC_ALPHA` (обычная прозрачность); `depthMask(false)`, `disableCull`.

**Пост-эффекты — два независимых способа (оба на ванильном API):**

1. **Свой `PostChain` из JSON в рантайме**: `new PostChain(rm, textureManager, mainTarget,
   "ns:shaders/post/x.json")`, вручную `addTempTarget("chakra", w, h)`, `addPass("ns:x", …)`,
   `pass.setSampler("DepthSampler", main::getDepthTextureId, w, h)`, `addPass("blit", …)`,
   `chain.resize(w, h)`, `chain.process(partialTick)`. Пересоздаётся при смене разрешения,
   закрывается на resource-reload и при выходе из мира. Так сделаны, например,
   `bijudama_residue`, `celestial_cataclysm`, `avatar_ultimate`, `body_impact`, `flight_sonic`.
2. **«Захват» единственного слота эффекта в `GameRenderer`** через accessor-миксин
   (`loadEffect(postChainLocation)` / `stopEffect()`), чтобы ванильный конвейер применил эффект сам.
   Так сделаны `eyeless_sight`, часть `byakugan_focus`.

Смешивать оба способа в кадре нельзя — только один эффект на кадр; в коде это учтено (владелец
проверяет, что `GameRenderer.currentEffect()` — именно его цепочка).

**Приёмы внутри шейдеров, которые дают «дорогой» вид:**

| Приём | Где | Суть |
| --- | --- | --- |
| Ray-marched volume в экранном кваде | `fx_beam`, `katon/fire632`, `jutsu_fx/fx_storm`, `fx_frost` | луч на пиксель маршируется через цилиндр/бокс/конус; предел — копия глубины сцены; премультиплицированный вывод |
| Прокси-геометрия вместо меша | те же | вместо тысяч квадов — один билборд/фуллскрин; вся форма в шейдере |
| Стохастический старт марша | `fx_beam` | `t0 += dt * hash(pixel + time)` — убирает полосы (banding) без лучей |
| Ограничение интеграла пути | `fx_beam` | `path = min(1, sqrt(6R/длина_пути))` — иначе длинный луч «пересвечивает» |
| Линзинг чёрной дыры | `jutsu_fx/singularity` | геодезика фотона как центральная сила `a = -1.5·Rs·h²·r/|r|⁵`, диск с доплером, фон сэмплится по искривлённому направлению, `gl_FragDepth` первого видимого объекта |
| Экранное искажение с depth-gate | `kamui/kamui_space366`, `fuinjutsu/distort`, `fx_distort` | `if (depth_at(newUV) < gate) return oldUV;` — искажение не «залезает» на передний план |
| Карта высот и воды под объёмом | `katon/fire632` | `Sampler3`: R = высота (24 блока над базой сетки), G = вода → огонь стоит на склоне/ступенях и шипит на воде; CPU заранее рисует сетку высот |
| Одна текстура = два канала шума | `katon/fire632` | G-канал — это R, сдвинутый на (37,17): два декоррелированных шума без второй текстуры |
| Процедурная 2D-графика с переключателем `Kind` | `genjutsu_glyph513`, `journey_paper514`, `clan_crest529` | в одном шейдере: пламя, уголёк, ворон→сюрикен, пузырь, лист, бумага с волокнами, воскрешение герба клана — вместо десятка текстур |
| «Аниме-полосы» вместо плавного градиента | `katon/fire632` | цвет по полосам (cel-shading) + резкая, но сглаженная кромка |
| Двухпроходный контур | `aura_outline` + `aura_revamped` | сначала «ядро» силуэта (alpha=1), затем аддитивный bloom по тому же контуру |
| Extrusion по нормали вместо масштаба | `aura_outline.vsh` | у игрока в 1.20.1 части модели с независимыми пивотами: глобальный `scale` даёт «вторую сущность», поэтому контур строится смещением по нормали, с пульсацией |

**Список шейдеров по семействам (57 `.fsh`)** — чтобы понимать объём работы, если повторять:

* `core/`: `aura_outline`, `aura_revamped`, `bijuu_blue_glow`, `bijudama_chakra356`,
  `indra_lightning_glow`, `chidori_field351`, `matatabi_surface351`, `itachi_iris342`,
  `magatama506`, `tenseigan_texture_coating`, `totsuka_flame492`, `ink_brush348`, `ink_liquid352`,
  `astral_portal`, `scan_ghost528`, `offline_portrait434`, `journey_paper514`, `clan_crest529`,
  `awaken529`, `butterfly510`, `genjutsu_*` (5), `kamui_*` (6), `koto_realm361`, `katon/fire632`,
  `katon/pvf`, `ninjutsu/rendertype_bubbled`, `fuinjutsu/distort`
* `core/jutsu_fx/`: `fx_beam`, `fx_fire`, `fx_fireball`, `fx_frost`, `fx_rift`, `fx_storm`,
  `fx_wave`, `fx_chrono`, `fx_distort`, `singularity`
* `program/` (полноэкранные пост-эффекты): `avatar_ultimate`, `celestial_cataclysm`,
  `body_impact`, `byakugan_focus`, `eyeless_sight`, `flight_sonic`, `bijuu_impact341`,
  `bijudama_residue356`, `jutsu_fx/radiation`, `jutsu_fx/juryuton_pressure`

Регистрация шейдеров — ванильная: `RegisterShadersEvent#registerShader(new ShaderInstance(rm,
ResourceLocation, DefaultVertexFormat.X), consumer)`, формат зависит от нужных атрибутов
(`POSITION_COLOR` / `POSITION_TEX` / `POSITION_TEX_COLOR_NORMAL`). Каждый шейдер обёрнут в
try/catch: не загрузился — пишется лог и рисуется «простой» вариант. Это правильный шаблон и для нас.

---

## 3. Аура и трансформации

Слой `NamhsAuraLayer` (~1 950 строк) — `RenderLayer<AbstractClientPlayer, PlayerModel>`, который
добавляется в рендерер игрока через accessor-миксин на список слоёв. Умеет несколько **профилей**:

* `outline` — inverted hull: ядро + аддитивное свечение, двухцветный градиент по шуму
  (`InnerColor`/`OuterColor` + `ColorThreshold`/`ColorRange`), `Expansion` и `PulseSpeed`;
* «флейм»/карточные ауры — наборы атласов, несколько концентрических оболочек с разной скоростью
  и фазой (дешёвый способ получить объём без геометрии);
* частичная аура (`aura_particles`) и «дымное тело» — партиклы по костям скина;
* молнии — процедурные сегменты по костям;
* «enhanced» — сплюснутые горизонтальные полосы/срезы (cross-sections), чтобы аура читалась как
  объёмный столб, а не как билборд;
* совместимость: при активном Iris/Oculus цвета считаются иначе (`shaderShellLayerColor` vs
  `vanillaShellLayerColor`) — иначе шейдерпак делает ауру плоской.

**Пресеты — датапак:** `data/namhs_naruto/aura_presets/*.json`
(`{"profile":"flame","color":"#39A8FF","secondary":"#D8F6FF","alpha":0.65,"intensity":0.8,
"scale":1.0,"visibleTicks":40}`). То есть внешний вид режима выносится в данные, а не в код.

---

## 4. Перекраска в рантайме (без текстур в jar)

`recolor/` — 142 класса, идея простая и очень переносимая:

* `RuntimeHueTextures` — `ResourceManagerReloadListener`, который читает PNG из пака, гоняет
  hue-ramp (`HueRamp`, 35 КБ) и регистрирует результат как `DynamicTexture` под синтетическим id.
  Кэш: LRU на 4 096 записей **и** бюджет 256 МБ (считается `w*h*4`), при переполнении текстура
  удаляется через `TextureManager.release`;
* `Recolorable*Particle` (≈50 обёрток) — свои `ParticleOptions` для ванильных типов партиклов
  (portal, flame, lava, splash, snowflake, sonic_boom, dragon_breath…), где цвет приходит из
  `HueParticleOptions`, а не из текстуры.

Практический вывод: цветовая вариативность техник достигается параметром, а не отдельным ассетом.

---

## 5. Движок техник (архитектура, а не контент)

```
JutsuEntry (данные: ~150 полей, JSON-совместимые)
   ├ behavior: "sphere"/"beam"/... → TechniqueBehavior (интерфейс)
   ├ behaviorParams: JsonObject   → нормируется BehaviorSchema
   ├ palette / scaling / progression / variant / requirements / control / summoning …
   ↓
TechniqueBehaviors.get(resolveId(entry))
TechniqueEngine.cast(caster, entry, stats, behavior[, debit])
   ├ событие TechniqueCastEvent (отменяемое, с причиной отказа для игрока)
   ├ BehaviorSchema.normalize(params) — clamp, типы, дефолты
   ├ behavior.validate(cast) → строка-отказ или пусто
   ├ TechniqueSessions.reserve() — глобальный лимит одновременных сессий
   ├ windup>0 || sustained() → TechniqueSession (Phase.WINDUP → SUSTAIN, age/progress)
   └ release(cast) / sustainTick(session) / end(session, reason)
```

Ключевые решения, которые стоит перенять концептуально:

1. **Схема параметров** (`BehaviorSchema`): у каждого поведения объявлены параметры
   (NUMBER/INTEGER/FLAG/COLOR/TEXT) с min/max/дефолтом и `Kind.GAMEPLAY|VISUAL`, имена
   переводятся через `translationPrefix`. Одна и та же схема нормализует JSON, рисует редактор
   (Jutsu Studio) и валидирует вход. Техника = строка данных + поведение, а не класс.
2. **Сессия с фазами**: `windup` (замах) и `sustain` (удержание) в одном объекте, `progress()`,
   `EndReason` (COMPLETED/RELEASED/INTERRUPTED/INVALID/REPLACED/STOPPED). Повторный каст по тому же
   свитку трактуется как «выключить».
3. **Один вход отмены** (`TechniqueCastEvent`) + запись причины отказа в `PersistentData`, чтобы HUD
   показал игроку «почему не скастовалось».
4. **Типизированные кирпичи** вместо одного монолитного метода: `JutsuBlast`, `JutsuCone`,
   `JutsuRay`, `JutsuDamage`, `JutsuGuidance`, `JutsuMotion`, `JutsuTerrain`, `JutsuBarrier`,
   `JutsuClash`, `JutsuDispel`, `JutsuStatusEffect`, `JutsuShake`. Поведение собирает технику из них.
5. **Масштабирование** (`JutsuScalingMath`): выходы `spell/melee/weapon/heal/genjutsu/summon/
   movement/utility/cost/cooldown/cast/stability/range/radius/duration`, «апстримы»
   `physical:body|physical:weapon|native:spell`, отдельные «снижения» для cost/cooldown и набор
   стихий. То есть сила техники — функция статов, уровня техники и стихии, а не константа.

---

## 6. Прочие системы, которые интересны как идеи

| Система | Файлы | Зачем нам |
| --- | --- | --- |
| Свой движок поз игрока | `client/anim/` (27 кл.: `AnimClip`, `AnimClipParser`, `AnimPose`, `AnimIK`, `AnimSpring`, `AnimNoise`, `AnimLayer`, `AnimBody`, `AnimCamera`, `AnimFirstPerson`) + `PlayerAnimEngineMixin`, `PlayerModelPlayerPoseMixin` | Читает **Bedrock/GeckoLib-формат** `*.animation.json` (bones/rotation/position/scale, `lerp_mode: catmullrom`, `pre`/`post`) и накладывает на ванильный `PlayerModel` **без зависимости от GeckoLib**. Это наш путь к качественным позам без нового рантайма |
| Кастомные RenderType | `NamhsAuraRenderTypes`, `NamhsBeamRenderTypes`, `ModRenderTypes`, `GsRenderTypes`, `CMRenderTypes`, `NuclearRenderTypes` | Шаблон `CompositeState`: shader + texture + transparency + `depthMask(false)` + additive; кэш `ConcurrentHashMap<ResourceLocation, RenderType>` |
| Совместимость с шейдерпаками | `NamhsShaderCompat` (рефлексия по `Iris.isPackInUseQuick/getPipelineManager`), `Veil*` миксины | Без этого любой наш экранный эффект будет «мигать» под Oculus/Iris |
| Условные миксины | `NamhsMixinConfigPlugin` + `MixinDependencyGuard` | Плагин читает байткод миксина, вытаскивает ссылки и применяет миксин только если все цели есть в игре и доступны на текущем дисте (dedicated server). Защита от `NoClassDefFoundError` на сервере/без Embeddium |
| Сеть для больших данных | `LargePayloadCodec`/`LargePayloadTransport` | gzip → нарезка по 24 000 Б → до 175 частей → сборка по UUID с TTL 30 с; лимиты 4 МБ packed / 16 МБ raw. Пригодится, если захотим отправлять атласы иконок или каталог техник клиенту, не раздувая пакеты |
| Колесо техник | `NamhsJutsuWheelScreenV4` (1 484 строки, ручной `BufferBuilder`-рендер), `NamhsJutsuSetManager` (5 655 строк!), 130+ пакетов | Наборы техник, слои, `C2SCommitWheelSelection`, `C2SCycleWheelSet`, `C2SNavigateWheelLayer`. У нас вместо колеса — экран комбо, поэтому интересна прежде всего модель «набор + слой + фиксация выбора» |
| NPC-фреймворк | `ninja/npc` (601), `data/.../npc_*` (personality, stages, teaching, sheets, combat, dialogue, names) | Полностью датапак-driven NPC: характер, стадии, обучение, боевые профили, листы. Это ответ на «как сделать NPC-шиноби без кода на каждого» |
| Поселения/выживание | `ninja/settlement` (129), `data/.../settlement_blueprints` (24), `survival_work` (299) | Строительство поселений по блупринтам и «работы» для клонов/рабочих — расширение нашей системы `WorkerJob` |
| Статы/прогрессия | `ninja/stat` (`StatDefinition(s)`, `StatSchema`, `StatOutputCurves`, `ScopedCombatOverrides`), `api/NamhsStatProgressionAPI` | Кривые «стат → выход» и «боевые оверрайды со скоупом» (временное изменение правила на бой/технику) |
| Публичный API | 78 фасадов в `api/` | У них всё, что может понадобиться аддонам/датапакам, вынесено в `Namhs*API` со `static`-методами и безопасными возвратами (int-коды вместо исключений) |

---

## 7. Что из этого реально применимо в нашем аддоне

Приоритет — по соотношению «эффект / риск» (риск = совместимость с шейдерпаками, перф, авторское право).

| # | Что сделать у нас (с нуля) | Что даёт | Трудоёмкость | Риск |
| --- | --- | --- | --- | --- |
| 1 | **Экранный «слой FX»**: `RenderLevelStageEvent` (AFTER_SKY / AFTER_ENTITIES / AFTER_LEVEL) + копия цвета/глубины + `FxDraw`-подобный помощник состояния + один ray-march шейдер для одной техники (например, лучевой удар) | Резкий скачок качества: объёмы, преломление, «настоящие» лучи | Средняя (2–3 файла + 1–2 шейдера) | Средний: нужен `isPerspective`-гейт, восстановление GL-состояния, тест с Oculus |
| 2 | **Inverted-hull аура** для трансформаций/режимов (двухпроходная: ядро + аддитивный bloom, extrusion по нормали, пульсация) | Читаемая аура без новых ассетов; работает как RenderLayer поверх игрока | Низкая/средняя | Низкий (не трогает кадр целиком) |
| 3 | **Пост-эффект через свой `PostChain`** (гэндзюцу, «глаз», удар) + закрытие/пересоздание на reload и resize | Полноэкранная обработка кадра ванильным механизмом, без миксинов | Средняя | Средний: одна цепочка на кадр, конфликт с Iris |
| 4 | **Перекраска**: свои «hue»-варианты 5–10 ванильных партиклов + LRU-кэш `DynamicTexture` с бюджетом памяти | Стихии и кланы без новых текстур | Низкая | Низкий |
| 5 | **Схема параметров техники** (`BehaviorSchema`-подобная) для 5–10 самых «числовых» техник + нормализация из JSON | Техники становятся данными; проще балансировать и валидировать | Средняя | Низкий (внутренняя архитектура) |
| 6 | **Bedrock-анимации для игрока**: свой парсер `*.animation.json` + слои/веса + инжект в `PlayerModel` | Позы каста/рывка/полёта без GeckoLib | Высокая | Средний (ломает ванильные позы при ошибках) |
| 7 | **Условные миксины** (плагин конфига + проверка зависимостей по байткоду) | Убирает класс крашей «мод есть/мода нет», безопасный dedicated server | Низкая | Низкий |

**Чего не делать:**

* не копировать ни шейдеры, ни Java-код, ни JSON-данные (ARR + AI-notice + правило `AGENTS.md`);
* не тащить их объём контента: 3 377 классов `jutsu_fx` + 760 клиентских рендереров — это
  десятикратный рост нашего jar и времени сборки;
* не повторять 96-шаговый ray-march без настройки качества и early-out по bounding-сфере — на
  слабых GPU это сразу просадка;
* не строить два пост-эффекта в одном кадре (второй перезапишет первый);
* не вызывать `glBlitFramebuffer`/менять FBO, не восстановив draw/read FBO — иначе «чёрный экран»
  или пропавший HUD.

---

## 8. Что осталось непроверенным (если понадобится глубже)

* `engine/technique/*` (322 класса портов 1.7.10-техник, «Source384») — как именно раскладывают
  оригинальную механику в `PortedTechnique` + `PortCasting`/`PortCombatMath`; полезно, если будем
  портировать чужие техники по поведению.
* `ninja/npc` (601 класс) — конкретные голы/мозги NPC, `NamhsNpcChannelEntity`, каст NPC-техник.
* `EngineClientSetup` / `TechniqueVisuals` — как связаны «серверное поведение» и «клиентский визуал»
  по `spell`/`visualProfile` без пакета на каждый эффект.
* `worldgen/village`, `settlement_blueprints` — генерация поселений по блупринтам.
* `content/jutsu_fx/client/hud` и `NamhsPngHudBatch` — батчинг PNG-HUD (как рисуют HUD без текстурных
  квадратов по одному).
