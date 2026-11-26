# Нормализовать namespace id техник аддона (`narutomod` → `narutoaddon`)

**Статус:** запланировано на следующее большое обновление (владелец, 26.11.2026)
**Приоритет:** высокий (идёт в следующий релиз вместе с балансом)
**Дата записи:** 16.11.2026

## Проблема

Техники аддона регистрируются в реестре под namespace `narutoaddon`
(`DeferredRegister.create(NarutoRegistries.ABILITY_REGISTRY_LOC, "narutoaddon")`),
и названия в lang лежат под `narutoaddon:<path>`. Но в **117 классах** техник
из 143 поле `ID` до сих пор объявлено как:

```java
public static final ResourceLocation ID = new ResourceLocation("narutomod", "<path>");
```

Это легаси с порта форка 1.11.0. Фактический ключ регистрации — `narutoaddon:<path>`,
а константа `ID` — просто вручную записанная строка.

Дополнительно `NarutoItems.createScroll(...)` записывает знания свитков как
`new ResourceLocation("narutomod", knowledge)`, хотя реестр — `narutoaddon:`.

## Почему это ещё не сломано

В коде уже есть обходы расхождения:

- `Mastery.canonical(id)` переводит `narutomod:<path>` → `narutoaddon:<path>`
  для прогресса освоения;
- `AbilityUnlocks.hasScroll` проверяет оба namespace (twin-fallback);
- `NarutoAbilities.byId` умеет резолвить оба варианта.

## Что сделать

1. **Заменить `ID` во всех классах техник** на `new ResourceLocation("narutoaddon", "<path>")`.
   Делать скриптом, только строки вида `ID = new ResourceLocation("narutomod", ...)`;
   не трогать ссылки на предметы/рецепты/структуры базы.
   Файлы: `src/main/java/com/sekwah/narutoaddon/abilities/jutsus/*.java`,
   `abilities/utility/*.java`.
2. **Перевести свитки** в `item/NarutoItems.java#createScroll` на `narutoaddon:`.
3. **Миграция сохранений:** старые свитки записаны как `narutomod:<path>`.
   Twin-проверка `AbilityUnlocks.hasScroll` уже читает оба варианта — проверить,
   что после смены namespace чтение старых сохранений не ломается. Освоение
   хранится под `narutoaddon:` — не затрагивается.
4. **Убрать костыли** после проверки: `Mastery.canonical`, twin-ветку в
   `AbilityUnlocks.hasScroll` (или оставить как страховку — решить отдельно).
5. Проверить все места, где `ID` сравнивается/пишется в NBT и данные:
   тумблеры (`ToggleState`), `AbilityUnlocks.BASE_REQUIREMENTS` (там ключи
   `ability:<path>` — от namespace не зависят), `COMBO_MAP`,scroll knowledge,
   `SkillData`/`MasteryData`.

## Проверка

- `.\gradlew.bat compileJava --offline` под JDK 17.
- В игре: прочитать свиток Расенгана/Расенсюрикена (новый и старый из
  сохранения), проверить, что техника появилась в меню J, освоение растёт,
  тумблеры (Шаринган/Бьякуган) включаются и сохраняются после перезахода,
  дерево скилов открывает узлы.

## Риски

- Механическая правка 117 файлов — легко задеть не те `ResourceLocation`.
- Смена namespace свитков без миграции могла бы «потерять» знания у старых
  сохранений; twin-fallback сейчас это прикрывает, удалять его только после
  проверки.
- Смена id тумблеров может сбросить сохранённое состояние стоек в старых мирах.
  Сначала выяснить, где хранится состояние тумблеров (по id или по пути).
