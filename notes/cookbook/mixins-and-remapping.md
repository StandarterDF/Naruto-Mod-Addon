---
domain: mixins-and-remapping
title: Миксины, refmap и переименование SRG ↔ official
tags: [mixin, refmap, srg, dev, jar]
signatures:
  - "No refMap loaded"
  - "Critical injection failure"
  - "@Redirect conflict"
  - "'static' modifier of handler method does not match target"
  - "NoSuchFieldError"
  - "Registering mixin config"
updated: 2026-11-27
---

## Инвариант

В проде Minecraft ходит по SRG-именам (`f_35978_`, `m_36063_`), а dev-среда — по official.
Миксин и `@Shadow` обязаны находить цель в обоих мирах: для методов это делает refmap, для полей —
только совпадение констант в байт-коде. Реобфусцированный релизный jar, подключённый как локальный,
`fg.deobf` не переименовывает — отсюда «в деве всё работает, на сервере/в проде падает».

## Симптом → Причина → Рецепт

| Симптом / строка в логе | Причина | Что делать |
| --- | --- | --- |
| `No refMap loaded`, `Critical injection failure ... could not find target` | В jar стороннего мода нет refmap, а dev работает на official-именах | Взять deobf-jar ForgeGradle, пропатчить `tools/patch_dev_jar.py`, подключить локальный `-dev.jar` вместо maven-строки |
| `@Shadow field f_... was not located`, `NoSuchFieldError: f_...` | Релизный jar реобфусцирован, refmap закрывает методы, но не `@Shadow`-поля | `tools/patch_curios_dev.py`: переписать константы SRG→official по `srg_to_official_1.20.1.tsrg`; убрать refmap из конфига |
| Миксин базы «не сработал» (двойной прыжок дважды) | У деобф-jar базы пустой манифест, `MixinConfigs` не зарегистрирован | Дописать манифест и пустой refmap в `libs/NarutoMod-1.20-1.8.1-deobf.jar`; проверить `Registering mixin config: mixins.narutomod.json` в логе |
| Инжект есть в исходнике, но эффекта нет | Цель переопределена без `super` (`Player#getDimensions`, `PlayerRenderer#scale`) | Вешать миксин на переопределение, а не на базовый метод; `-Dmixin.debug.export=true` и `run/.mixin.out/class/` |
| `'static' modifier of handler method does not match target` | У redirect/inject-handler не совпал `static` с целевым методом; `GETSTATIC` внутри instance-метода всё равно требует instance-handler | Убрать/добавить `static` у handler по целевому методу; для `GETSTATIC` исходное значение поля не передаётся — читать его внутри handler, сигнатура = аргументы целевого метода + возвращаемый тип |
| `@Redirect conflict. Skipping ... already redirected by <мод>` → затем `Critical injection failure: Redirector ... failed injection check, (0/1) succeeded` и `EarlyLoadingException: Could not execute entrypoint stage 'client'` на старте клиента | Точка вызова у `@Redirect` **одноосная**: два мода не могут перенаправить один и тот же `INVOKE`. При равном приоритете побеждает чужой redirect, наш молча пропускается, а обязательная проверка (`require` по умолчанию 1) валит инициализацию игры, хотя наш миксин чисто косметический. В сборке `Dragonfyre` так сцепились `apoli` (Origins, `LivingEntityRendererMixin#preventFeatureRendering`) и `PhasingBodyRenderMixin` на `RenderLayer#render` | Не воевать приоритетами (чужой redirect тоже может быть обязательным) и по возможности уйти с одноосной точки: скрывать слои, временно очищая `LivingEntityRenderer#layers` в `HEAD`/`RETURN` `render`. Если redirect остаётся, ставить `require = 0` — деградация косметики лучше краша модпака |

## Общие правила профилактики

- Один и тот же миксин проверяют и в дев-клиенте, и в сборке; «в деве работает» ничего не доказывает.
- Access transformer не доезжает до compile-classpath — приватные поля открывать mixin-аксессором.
- Не делать свой аналог миксина базы без отключения базового (`BaseDoubleJumpDisarmMixin`).
- Чужой код из `*-deobf.jar` 1.11.0 не копировать — только изучать поведение.
