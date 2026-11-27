# Branch node gating — основное правило прогрессии по веткам

Статус: **утверждённое основное правило плана** (не реализация). Java, ресурсы, конфиги и `docs/`
не изменялись. Обобщает обязательное правило Врат (TAIJUTSU 3/6/8/10/13/16) на **все 22 ветки**
`SkillBranch` и **все 361 узел** (193 unlock-узла + 168 passive-узлов).

Связанные документы:
- [`progression-plan.md`](progression-plan.md) §14 — краткое резюме.
- [`technical-plan.md`](technical-plan.md) §10 — реализация.
- [`playthrough.md`](playthrough.md) §16 — маршрут игрока.
- [`README.md`](README.md) — индекс каталога.

---

## 1. Зачем

Раньше игрок мог купить один дорогой узел (например, `sharingan_eye` или `sage_chakra_cloak`) и
пользоваться только им, не развивая ветку. Владелец утвердил: **каждая глубокая техника требует
системной прокачки своей ветки**, а не покупки одного узла. Техника не должна ощущаться
«вырванной из контекста»: Шаринган требует развития глаза, Мангэкё — развития Шарингана,
Сусаноо — ещё большего развития, и т.д. То же для Бьякугана/Тенсейгана, Кендзюцу/великих мечей,
SAGE/плащей, CLONES, Врат, стихий.

Принцип: **корень ветки покупается свободно; каждый unlock-узел получает `requiredBranchTier`;
пассивные узлы не требуют branch tier** (иначе возникают циклы: узел нужен сам себе).

---

## 2. Метрики

Считаются **только по своей ветке** (`SkillBranch`), по **уникальным купленным узлам**.

- `branchNodeCount(branch, unlocked)` — число купленных узлов ветки (включая passive/utility).
  Уникальность: один и тот же `ResourceLocation` считается один раз; дубликаты/повторная покупка
  не увеличивают счётчик.
- `branchNodeRatio(branch, unlocked)` — `count / totalNodesInBranch` (0..1). Используется для
  малой примеси в cross-mastery.
- `branchNodeTier(branch, count)` — ступень по пороговой таблице ветки (0..5, для TAIJUTSU 0..6).
  Tier 0 — до первого порога (ветка почти не развита).

Учёт:
- Passive/utility узлы **считаются** (например `body_balance`, `body_current`, `gates_stamina`).
- Unlock-узлы (с `ability:`/`mechanic:`/`worker:`) **считаются**.
- Узлы других веток **не** считаются, даже если имя похоже (например `taijutsu_blade_parry`
  лежит в `KENJUTSU`, а не в `TAIJUTSU`).
- Счётчик не зависит от mastery, свитков и боссов — только от факта покупки узла.

---

## 3. Общий принцип назначения `requiredBranchTier`

1. **Корень ветки** (единственный узел без prerequisites, `node(...)` с предком «нет») покупается
   свободно: `requiredBranchTier = 0`.
2. **Passive-узлы** (`node(...)`) никогда не требуют branch tier. Они — топливо для набора tier:
   игрок покупает их, чтобы разблокировать глубокие техники.
3. **Unlock-узлы** (`unlock(...)`) получают `requiredBranchTier` от 1 до 4 (в редких случаях 5 —
   см. ниже). Чем глубже/дороже техника, тем выше tier.
4. **Tier 5** ветки = «ветка почти полностью куплена» (порог = `N-1` или `N` nodes). Он **никогда
   не является условием покупки unlock-узла** — иначе узел требовал бы сам себя. Tier 5
   используется для UI («ветка завершена»), cross-mastery-бонуса и поздних условий, не для
   `canPurchaseUnlock` unlock-узлов. Это жёсткое правило защиты от дедлоков.
5. Глубокие техники должны требовать развития ветки, а не покупки одного дорогого узла: tier
   растёт вместе с ценой/глубиной, а не скачет.

Порядок проверки в `canPurchaseUnlock` (добавляется пунктом между 1 и 2 из §13.2
`progression-plan.md`):

1. Узел-предок в дереве куплен.
2. **`branchNodeTier(branch, branchNodeCount(...)) >= skill.requiredBranchTier`** (новый пункт).
3. Базовая техника/глаз/предмет-основа куплен/изучен.
4. Свиток известен.
5. Мировой майлстоун выполнен.
6. Собственный `rawLevel`/raw mastery порог.
7. Дополнительные статические условия.
8. Только после этого — проверка очков и списание.

---

## 4. Пороговые таблицы (22 ветки)

### 4.1 Общая формула (для веток без спец-правила)

Для ветки из `N` узлов (passive + unlock) пороги tier 1..5:

```
threshold[t] = max(threshold[t-1] + 1, ceil(N * t / 5))   для t = 1..5
threshold[5] = N   (ветка полностью куплена)
```

с дополнительным ограничением `threshold[t] <= N` и строгой монотонностью. Для маленьких веток
(`N < 8`) пороги корректируются вручную, чтобы не было повторяющихся/невозможных значений и
чтобы `threshold[1] <= passiveCount` (иначе первый unlock недостижим). Корректировки отмечены
в таблице примечанием.

### 4.2 TAIJUTSU — специальная лестница Врат (утверждена, не ослаблять)

| Tier | Порог (купл. узлов TAIJUTSU) | Смысл |
|---:|---:|---|
| 0 | 0–2 | базовая цепочка не собрана |
| 1 | ≥3 | 1–3 Врата |
| 2 | ≥6 | 4 Врата |
| 3 | ≥8 | 5 Врат |
| 4 | ≥10 | 6 Врат (+ Визер) |
| 5 | ≥13 | 7 Врат (+ Визер + дракон) |
| 6 | ≥16 (все) | 8 Врат (+ Визер + дракон + Варден) |

Узлы веток `GATES` и `KENJUTSU` **не** считаются, даже с именами `taijutsu_*`.

### 4.3 Пороги для всех 22 веток

| # | Ветка | Узлов (N) | Passive | Unlock | Пороги tier 1..5 (count) | Примечание |
|---:|---|---:|---:|---:|---|---|
| 1 | CORE | 26 | 26 | 0 | 6 / 11 / 16 / 21 / 26 | нет unlock-узлов; только статы |
| 2 | ATHLETICS | 35 | 29 | 6 | 3 / 14 / 21 / 28 / 35 | — |
| 3 | TAIJUTSU | 16 | 8 | 8 | 3 / 6 / 8 / 10 / 13 (+16 = tier 6) | спец. лестница Врат |
| 4 | KENJUTSU | 21 | 4 | 17 | 4 / 6 / 11 / 14 / 21 | порог 1 снижен до 4 (passive=4) |
| 5 | MEDICINE | 5 | 2 | 3 | 1 / 2 / 3 / 4 / 5 | — |
| 6 | FIRE | 5 | 2 | 3 | 1 / 2 / 3 / 4 / 5 | — |
| 7 | WATER | 5 | 2 | 3 | 1 / 2 / 3 / 4 / 5 | — |
| 8 | EARTH | 8 | 3 | 5 | 2 / 4 / 5 / 7 / 8 | — |
| 9 | WIND | 8 | 4 | 4 | 2 / 4 / 5 / 7 / 8 | — |
| 10 | WOOD | 5 | 3 | 2 | 1 / 2 / 3 / 4 / 5 | — |
| 11 | CLONES | 33 | 13 | 20 | 7 / 14 / 20 / 27 / 33 | — |
| 12 | SPACE | 10 | 4 | 6 | 2 / 4 / 6 / 8 / 10 | — |
| 13 | MIND | 17 | 6 | 11 | 4 / 7 / 11 / 14 / 17 | — |
| 14 | SAGE | 19 | 5 | 14 | 4 / 8 / 11 / 13 / 19 | пороги 3/4 сдвинуты (deadlock-защита) |
| 15 | GATES | 8 | 4 | 4 | 2 / 4 / 5 / 7 / 8 | — |
| 16 | SHARINGAN | 22 | 8 | 14 | 5 / 9 / 12 / 16 / 22 | пороги 3/4 сдвинуты |
| 17 | RINNEGAN | 21 | 7 | 14 | 5 / 9 / 12 / 15 / 21 | пороги 3/4 сдвинуты |
| 18 | BYAKUGAN | 23 | 8 | 15 | 5 / 10 / 14 / 18 / 23 | пороги 3/4 сдвинуты |
| 19 | DHARMA | 22 | 9 | 13 | 5 / 9 / 12 / 18 / 22 | пороги 3/4 сдвинуты |
| 20 | TENSEIGAN | 25 | 9 | 16 | 5 / 10 / 12 / 16 / 25 | пороги 3/4 сдвинуты |
| 21 | SENRIGAN | 15 | 5 | 10 | 3 / 6 / 8 / 11 / 15 | пороги 3/4 сдвинуты |
| 22 | SIX_PATHS | 12 | 7 | 5 | 3 / 5 / 8 / 10 / 12 | — |

Итого: 22 ветки, 361 узел, 193 unlock-узла. Сумма узлов = 361 (проверено по `Skill.java`).

---

## 5. Назначение `requiredBranchTier` для unlock-узлов (193 шт.)

Тier 0 — свободно (только корень/пассивки). Unlock-узлы получают tier 1..4. Tier 5 = полная ветка,
не условие покупки.

### 5.1 CORE (0 unlock)
Нет unlock-узлов; ветка даёт статы/реген/стоимость/КД. Tier используется только для cross-mastery.

### 5.2 ATHLETICS (6 unlock)
| Узел | Tier | Обоснование |
|---|---:|---|
| `agility_jump` | 1 | базовая мобильность |
| `agility_beast_carry` | 1 | утилита ранняя |
| `agility_shunshin` | 2 | мобильность среднего уровня |
| `agility_water_walk` | 1 | ситуативная мобильность |
| `agility_adhesion` | 3 | продвинутая мобильность |
| `agility_blade_rain` | 3 | продвинутая техника |

### 5.3 TAIJUTSU (8 unlock)
Использует спец. лестницу (tier 1..3 здесь; tier 4..6 зарезервированы под Врата).

| Узел | Tier (TAIJUTSU) | Порог count |
|---|---:|---:|
| `body_fist` | 1 | ≥3 |
| `taijutsu_projectile_cut` | 2 | ≥6 |
| `taijutsu_drunken_fist` | 2 | ≥6 |
| `taijutsu_palm_block` | 2 | ≥6 |
| `taijutsu_size_expansion` | 3 | ≥8 |
| `taijutsu_flame_fist` | 3 | ≥8 |
| `taijutsu_water_hand` | 3 | ≥8 |
| `taijutsu_bone_bullets` | 3 | ≥8 |

### 5.4 KENJUTSU (17 unlock)
| Узел | Tier | Обоснование |
|---|---:|---|
| `taijutsu_blade_parry` | 1 | раннее парирование |
| `ken_chakra_whetstone` | 1 | базовое точило |
| `ken_kusa_giri` | 2 | ранние клинковые техники |
| `ken_kesa_giri` | 2 | ранние клинковые техники |
| `ken_kamae` | 2 | стойка |
| `ken_bleeding_blade` | 2 | кровоточащий порез |
| `taijutsu_bone_tools` | 2 | костяной мультитул |
| `ken_elemental_edge` | 3 | элемент в клинке |
| `taijutsu_vacuum_blade` | 3 | вакуумный клинок |
| `taijutsu_camellia_dance` | 3 | Камелия-танец |
| `ken_hiramekarei` | 4 | искусство великого меча |
| `ken_shibuki` | 4 | искусство великого меча |
| `ken_samehada` | 4 | искусство великого меча |
| `ken_kubikiribocho` | 4 | искусство великого меча |
| `ken_nuibari` | 4 | искусство великого меча |
| `ken_kiba` | 4 | искусство великого меча |
| `ken_kabutowari` | 4 | искусство великого меча |

### 5.5 MEDICINE (3 unlock)
| Узел | Tier |
|---|---:|
| `body_feeding` | 1 |
| `body_shield` | 2 |
| `body_regen` | 3 |

### 5.6 FIRE (3 unlock)
| Узел | Tier |
|---|---:|
| `elem_fire` | 1 |
| `elem_campfire` | 2 |
| `elem_fire_breath` | 3 |

### 5.7 WATER (3 unlock)
| Узел | Tier |
|---|---:|
| `elem_water` | 1 |
| `elem_water_breath` | 2 |
| `elem_irrigation` | 3 |

### 5.8 EARTH (5 unlock)
| Узел | Tier |
|---|---:|
| `elem_ore_excavation` | 1 |
| `elem_ore_vein` | 2 |
| `elem_wide_dig` | 2 |
| `elem_ore_sense` | 3 |
| `elem_earth_wall` | 3 |

### 5.9 WIND (4 unlock)
| Узел | Tier |
|---|---:|
| `elem_lightning_mode` | 1 |
| `elem_wind_breath` | 0 |
| `elem_rasengan` | 3 |
| `elem_rasenshuriken` | 4 |

### 5.10 WOOD (2 unlock)
| Узел | Tier |
|---|---:|
| `elem_mokuton_growth` | 1 |
| `elem_wood_breath` | 2 |

### 5.11 CLONES (20 unlock)
| Узел | Tier |
|---|---:|
| `agility_shuriken_shadow` | 1 |
| `clone_shadow` | 0 |
| `clone_decoy` | 1 |
| `clone_medic` | 2 |
| `clone_swap` | 2 |
| `clone_water` | 2 |
| `clone_mud` | 2 |
| `clone_sparring` | 2 |
| `labour_worker` | 0 |
| `clone_clay` | 3 |
| `clone_sacrifice` | 3 |
| `clone_meditation` | 0 |
| `clone_chibi` | 3 |
| `clone_multi` | 3 |
| `clone_recall` | 0 |
| `labour_chop` | 3 |
| `labour_mine` | 3 |
| `labour_hunt` | 0 |
| `labour_fish` | 3 |
| `clone_storage` | 4 |

### 5.12 SPACE (6 unlock)
| Узел | Tier |
|---|---:|
| `space_silencer` | 1 |
| `space_marker` | 1 |
| `space_thread` | 2 |
| `space_adaptation` | 0 |
| `space_kamui` | 3 |
| `space_phasing` | 4 |

### 5.13 MIND (11 unlock)
| Узел | Tier |
|---|---:|
| `mind_sensing` | 1 |
| `mind_nightvision` | 1 |
| `mind_genjutsu` | 0 |
| `mind_kai` | 2 |
| `mind_henge` | 2 |
| `mind_smoke` | 2 |
| `mind_shadow_grab` | 3 |
| `mind_transfer` | 3 |
| `mind_silence` | 3 |
| `mind_player_genjutsu` | 4 |
| `mind_face_swap` | 4 |

### 5.14 SAGE (14 unlock)
| Узел | Tier | Обоснование |
|---|---:|---|
| `sage_guardian` | 1 | ранняя связь со стражем |
| `body_senjutsu` | 0 | сбор природной энергии |
| `sage_curse_seal_one` | 1 | Проклятая печать I |
| `medical_katsuyu` | 2 | Катсую |
| `sage_curse_seal_two` | 2 | Проклятая печать II |
| `sage_orochimaru_body` | 2 | Тело Орочимару |
| `sage_chakra_cloak` | 3 | Плащ чакры |
| `sage_seal_vessel` | 3 | Печать-сосуд |
| `body_sage_mode` | 0 | Режим Мудреца |
| `sage_tailed_cloak` | 4 | Хвостатый плащ |
| `sage_divided_cloak` | 4 | Разделённый плащ |
| `sage_seal_break` | 4 | Разрыв печати |
| `sage_perfect_cloak` | 4 | Совершенный плащ |
| `sage_tailed_ball` | 4 | Шар хвостатого зверя |

### 5.15 GATES (4 unlock)
| Узел | Tier |
|---|---:|
| `body_eight_gates` | 1 |
| `taijutsu_gate_peacock` | 2 |
| `taijutsu_gate_tiger` | 3 |
| `taijutsu_gate_elephant` | 4 |

### 5.16 SHARINGAN (14 unlock)
| Узел | Tier | Обоснование |
|---|---:|---|
| `mind_intent_reading` | 1 | раннее чтение намерений |
| `sharingan_eye` | 1 | базовый Шаринган |
| `sharingan_chakra_trail` | 2 | след чакры |
| `sharingan_suggestion` | 2 | внушение |
| `sharingan_tsukuyomi` | 3 | Цукуёми (Мангэкё) |
| `sharingan_kurai` | 3 | Курай (Мангэкё) |
| `sharingan_illusory_double` | 3 | иллюзорный двойник |
| `sharingan_amaterasu` | 3 | Аматэрасу (Мангэкё) |
| `sharingan_izanagi` | 4 | Изанаги |
| `sharingan_izanami` | 4 | Изанами |
| `sharingan_kotoamatsukami` | 4 | Котоамацуками |
| `sharingan_susanoo` | 4 | Сусаноо |
| `sharingan_susanoo_kagutsuchi` | 4 | Сусаноо: Кагуцути |
| `sharingan_kagutsuchi` | 4 | Кагуцути |

### 5.17 RINNEGAN (14 unlock)
| Узел | Tier |
|---|---:|
| `eye_rinnegan` | 0 |
| `eye_attract` | 1 |
| `eye_rod` | 2 |
| `eye_push` | 2 |
| `eye_absorb` | 2 |
| `eye_residual` | 3 |
| `eye_naraka` | 3 |
| `eye_asura` | 3 |
| `eye_tensei` | 4 |
| `eye_transfer` | 4 |
| `eye_chains` | 4 |
| `eye_shell` | 4 |
| `eye_limbo` | 4 |
| `rinnegan_prison` | 4 |

### 5.18 BYAKUGAN (15 unlock)
| Узел | Tier |
|---|---:|
| `byakugan_eye` | 0 |
| `byakugan_rotation` | 1 |
| `byakugan_scale` | 2 |
| `byakugan_pool` | 2 |
| `byakugan_pure_flow` | 2 |
| `juken_stance` | 2 |
| `byakugan_surgical` | 3 |
| `byakugan_grip` | 3 |
| `byakugan_sonar` | 3 |
| `juken_purge` | 3 |
| `byakugan_sixty_four` | 4 |
| `byakugan_air_palm` | 4 |
| `byakugan_circular_block` | 4 |
| `byakugan_palm_lance` | 4 |
| `byakugan_collapse` | 4 |

### 5.19 DHARMA (13 unlock)
| Узел | Tier |
|---|---:|
| `dharma_eye` | 0 |
| `dharma_gate` | 2 |
| `dharma_pocket` | 2 |
| `dharma_lock` | 3 |
| `dharma_wheel` | 3 |
| `dharma_aura` | 3 |
| `space_drill` | 3 |
| `black_rod_throw` | 3 |
| `cube_summon` | 3 |
| `dharma_hack` | 4 |
| `size_shift` | 4 |
| `dimension_banish` | 4 |
| `armor_collapse` | 4 |

### 5.20 TENSEIGAN (16 unlock)
| Узел | Tier |
|---|---:|
| `tenseigan_eye` | 0 |
| `tenseigan_trajectory` | 2 |
| `tenseigan_jump` | 2 |
| `tenseigan_meteor` | 3 |
| `tenseigan_orbs` | 3 |
| `gravity_well` | 3 |
| `telekinesis_loot` | 3 |
| `projectile_reflect` | 4 |
| `gravity_press` | 4 |
| `zero_gravity` | 4 |
| `orb_shot` | 4 |
| `orb_cocoon` | 4 |
| `golden_wheel` | 4 |
| `flesh_rupture` | 4 |
| `gravity_drill` | 4 |
| `otsutsuki_will` | 4 |

### 5.21 SENRIGAN (10 unlock)
| Узел | Tier |
|---|---:|
| `senrigan_eye` | 1 |
| `senrigan_sight` | 2 |
| `senrigan_flight` | 2 |
| `senrigan_evasion` | 3 |
| `senrigan_guidance` | 3 |
| `senrigan_pulse` | 3 |
| `senrigan_freecam` | 4 |
| `senrigan_deathmark` | 4 |
| `senrigan_deathstep` | 4 |
| `senrigan_world` | 4 |

### 5.22 SIX_PATHS (5 unlock)
| Узел | Tier |
|---|---:|
| `six_paths_yin_yang` | 2 |
| `six_paths_mode` | 3 |
| `six_paths_launch` | 3 |
| `six_paths_guard` | 3 |
| `six_paths_form` | 4 |

---


### 5.23 Входные исключения (tier 0 для unlock-узлов)

Следующие unlock-узлы имеют `requiredBranchTier = 0`, чтобы ветка могла быть начата или чтобы
открыть подцепочку пассивов/техник без дедлока (см. симуляцию requires-графа):

- `body_sage_mode`
- `body_senjutsu`
- `byakugan_eye`
- `clone_meditation`
- `clone_recall`
- `clone_shadow`
- `dharma_eye`
- `elem_wind_breath`
- `eye_rinnegan`
- `labour_hunt`
- `labour_worker`
- `mind_genjutsu`
- `space_adaptation`
- `tenseigan_eye`

## 6. Проверка отсутствия дедлоков

Для каждого gated unlock-узла с tier `t` должно выполняться:

```
passiveCount(branch) + #{unlock в ветке с tier < t}  >=  threshold[t]
```

то есть ещё до покупки этого узла игрок мог набрать нужный tier, покупая только пассивки и
более ранние unlock-узлы. Проверка выполнена скриптом `tmp/verify_gating.py`:
- 193 unlock-узла назначены ровно один раз (совпадает с `Skill.java`).
- Все пороги строго возрастают, последний ≤ N.
- Условие отсутствия дедлока выполняется для всех 193 узлов.
- Tier 5 никогда не используется как условие покупки unlock-узла.

Дополнительно: корень ветки (`node(...)` без предка) имеет tier 0 и покупается свободно, поэтому
любая ветка может быть начата. Первый unlock в ветке всегда имеет tier 1, а `threshold[1]`
подобран так, что `passiveCount >= threshold[1]` (или, для KENJUTSU, порог снижен до 4).

---

## 7. Примеры (как это ощущается в игре)

### 7.1 Шаринган → Мангэкё → Сусаноо
- `sharingan_base` (passive) → `sharingan_insight` (passive) → `sharingan_eye` unlock (tier 1,
  нужно ≥5 узлов Шарингана: 8 пассивок хватает).
- `sharingan_tsukuyomi` / `sharingan_amaterasu` / `sharingan_kurai` / `sharingan_illusory_double`
  (tier 3, нужно ≥12 узлов).
- `sharingan_susanoo`, `sharingan_izanagi`, `sharingan_izanami`, `sharingan_kotoamatsukami`,
  `sharingan_kagutsuchi`, `sharingan_susanoo_kagutsuchi` (tier 4, нужно ≥16 узлов).
- Плюс мировые гейты: Мангэкё-техники — после Визера; Изанаги/Изанами/Котоамацуками — после дракона.

### 7.2 Бьякуган → Тенсейган
- `byakugan_base` ... `byakugan_eye` (tier 1, ≥5 узлов).
- Стойка Мягкого кулака и ранние техники (tier 2, ≥10 узлов).
- Средние техники (tier 3, ≥14 узлов).
- Поздние (`byakugan_sixty_four`, `byakugan_air_palm`, `byakugan_circular_block`,
  `byakugan_palm_lance`, `byakugan_collapse`) (tier 4, ≥18 узлов).
- Тенсейган — отдельная ветка `TENSEIGAN`: глаз (tier 1) → гравитация/орбы (tier 2–3) →
  `otsutsuki_will`/`flesh_rupture`/`golden_wheel` (tier 4, ≥16 узлов) + майлстоун дракона.

### 7.3 Кендзюцу → великие мечи
- Корень `kenjutsu` + `ken_whetstone` (passive) → `ken_chakra_whetstone`, `ken_kusa_giri`,
  `ken_kesa_giri`, `ken_kamae`, `ken_bleeding_blade`, `taijutsu_bone_tools` (tier 1–2).
- `ken_elemental_edge`, `taijutsu_vacuum_blade`, `taijutsu_camellia_dance` (tier 3).
- Семь великих мечей (`ken_hiramekarei`, `ken_shibuki`, `ken_samehada`, `ken_kubikiribocho`,
  `ken_nuibari`, `ken_kiba`, `ken_kabutowari`) — tier 4, нужно ≥14 узлов Кендзюцу.
  Плюс предмет в инвентаре для покупки (§4.7 `technical-plan.md`).

### 7.4 SAGE → плащи
- `sage_core` + `body_senjutsu` + `sage_curse_seal_one` (tier 1, ≥4 узлов SAGE).
- `sage_chakra_cloak` (tier 3, ≥11 узлов) + Древний страж + Печать I ≥25%.
- `sage_tailed_cloak`, `sage_divided_cloak`, `sage_perfect_cloak`, `sage_seal_vessel`,
  `sage_seal_break`, `sage_tailed_ball`, `body_sage_mode` (tier 4, ≥13 узлов) + боссы.

### 7.5 CLONES → мультиклон/рабочие
- `clone_focus` (passive) → `clone_shadow` (tier 1) → `clone_medic`/`clone_swap`/`clone_water`/
  `clone_mud`/`clone_sparring`/`labour_worker` (tier 2).
- `clone_clay`, `clone_sacrifice`, `clone_meditation`, `clone_chibi`, `clone_multi`,
  `clone_recall`, `labour_chop`/`mine`/`hunt`/`fish` (tier 3).
- `clone_storage` (tier 4, ≥27 узлов CLONES).

### 7.6 GATES → Врата и искусства
- `gates_core`, `gates_stamina`, `gates_stamina2`, `gates_flow` (passive) →
  `body_eight_gates` (tier 1) → `taijutsu_gate_peacock` (tier 2) → `taijutsu_gate_tiger`
  (tier 3) → `taijutsu_gate_elephant` (tier 4).
- Плюс спец. лестница TAIJUTSU 3/6/8/10/13/16 и боссы для 6–8 Врат.

### 7.7 Стихии
- FIRE/WATER/EARTH/WIND/WOOD: корень/ранние дыхания tier 1–2, поздние техники (огненное дыхание,
  Расенган/Расенсюрикен, земляная стена) tier 3–4. Маленькие ветки (5 узлов) имеют пороги
  1/2/3/4/5 без дедлоков.

---

## 8. Legacy (старые сохранения)

- Уже купленные узлы **не отбираются**. `legacyModeExceptions` и grandfather сохраняются.
- Новые покупки идут по строгим правилам: `canPurchaseUnlock` проверяет branch tier для
  **новых** узлов.
- Для mastery-примеси (`TechniqueDependencies`) legacy-персонажи получают `branchNodeRatio` по
  фактически купленным узлам (без grandfather-исключения, т.к. это бонус, а не гейт).
- `debug/hardProgressionEnabled=false` остаются операторскими обходами для тестов и легаси-серверов.
- Счётчик узлов для legacy считается по фактически купленным узлам, без восстановления
  «как будто куплено всё».

---

## 9. UI

- `SkillTreeScreen`: показывать для ветки `N/M` купленных узлов, текущий tier, следующий порог
  и lock reason «нужно K узлов ветки X» для заблокированного unlock-узла.
- `JutsuScreen`: показывать причину блокировки техники (ветка не развита / нужен tier K).
- Клиент не отправляет покупку для заблокированного узла; использует тот же расчёт
  `branchNodeCount`/`branchNodeTier` на синканном NBT.
- `GateCounterOverlay` (для TAIJUTSU) показывает следующий порог Врат отдельно.
- Все строки — через `en_us.json`/`ru_ru.json`.

---

## 10. Риски и что плейтестить

1. **Слишком жёсткие tier-гейты** на маленьких ветках (5 узлов): игрок может не добраться до
   tier 4, если ветка маленькая. Митигация — маленькие ветки имеют пороги 1/2/3/4/5 и max tier
   unlock не выше 3 (FIRE/WATER/MEDICINE/WOOD), tier 4 зарезервирован под «ветка почти полная».
2. **Порядок покупки**: игрок может купить пассивки в «неправильном» порядке. Митигация — tier
   зависит только от количества, а не от конкретных узлов; любой набор из K узлов даёт tier.
3. **Циклы**: проверены скриптом; пассивки не требуют tier, unlock-узлы не требуют сами себя.
4. **Legacy**: старые персонажи не теряют доступ, но новые покупки строгие. Проверить миграцию.
5. **Cross-mastery примесь (w≈0.1)**: не должна ломать кривую кастов; плейтестить, что ветка,
   купленная целиком, даёт ощутимый, но не доминирующий бонус.
6. **UI**: проверить, что `N/M`, tier, следующий порог и lock reason отображаются корректно и не
   дублируются.
7. **Баланс**: проверить, что глубокие техники (Сусаноо, великие мечи, Совершенный плащ,
   Шесть Путей) ощущаются «заслуженными», а не заблокированными произвольно.

---

## 11. Реализация (см. `technical-plan.md` §10)

- `ProgressionRules.branchNodeCount/branchNodeRatio/branchNodeTier`.
- `Skill.requiredBranchTier` (поле в `Skill` или таблица в `ProgressionRules`).
- `canPurchaseUnlock` проверяет branch tier.
- `NarutoConfig.branchNodeGatingEnabled` (default `true`).
- Клиент: `SkillTreeScreen`/`JutsuScreen`.
- Тесты: deadlock-проверка, tier-расчёт, legacy.
