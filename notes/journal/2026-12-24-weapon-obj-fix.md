# Модели оружия: вертикали текстур и нормали (24.12.2026)

* Портированные из `NarutoMod-Update-(27.11.2022) (1).jar` OBJ-мечи (`kubikiribocho`, `samehada`,
  `shibuki`, `hiramekarei`, `hidan_scythe`, `kiba`, `kabutowari`, `nuibari`, `minato_kunai`, `kunai`,
  `shuriken`, `poisoned_needles`) во всех `*_model.json` (namespace `narutomod` и дубли в
  `narutoaddon`) имели ключ `"flip-v": true`. Forge 1.20.1 `ObjLoader` читает `flip_v`
  (подчёркивание), а 1.7.10 `WavefrontObject` Mathioks'а всегда делал `1 - v` — поэтому развёртка
  в игре была не перевёрнута и «вертикали» текстур уезжали. Ключ заменён на `"flip_v": true`.
* В `assets/narutomod/models/weapon/*.obj` (и копиях `assets/narutoaddon/models/weapon/*.obj`)
  нормали после нормализации осей не совпадали с гранями (средняя проекция `vn` на нормаль грани
  0.0–0.33 у `kubikiribocho`, `samehada`, `hidan_scythe`, `hiramekarei`, `kabutowari`,
  `minato_kunai`, `kunai`, `shuriken`). Нормали повёрнуты тем же преобразованием, что и вершины;
  теперь проекция `vn` на нормаль грани = 1.0 на всех моделях (как в исходных OBJ).
* Проверка: скрипты рендера/сверки в `tmp/weapon_compare/`, статические проверки — `verify_all.py`.
  В игре проверяет владелец.
