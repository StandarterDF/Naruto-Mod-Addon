# Снег, Аматэрасу на кромке и живая кирка (25.12.2026)

- **Хождение по воде и рыхлый снег.** `WaterWalkAbility#checkSteadyNormalFastPush` считает
  `Blocks.POWDER_SNOW` под ногами третьей поверхностью рядом с водой/лавой (расход 0.12/тик,
  освоение, HUD). `mixin/common/PowderSnowBlockMixin` возвращает `true` из
  `PowderSnowBlock#canEntityWalkOnPowderSnow` для игрока с активным `water_walk` и для клона с
  `ShadowCloneEntity#isWaterWalking()`. Миксин добавлен в `mixins.narutoaddon.json`.
- **Стихийная кромка + Шаринган + огонь.** В `ElementalEdgeAbility#onMeleeHit` ветка `FIRE` при
  `NarutoConfig.sharinganEnabled && SharinganAbility.isActive(data)` вызывает
  `AmaterasuEvents.infuse(level, victim, caster, BlackFlameArts.burnTicks(data))` вместо
  `setOnFire`; остальные стихии не менялись.
- **Живая кирка без кирки в руках.** В `OreVeinMiningAbility` удалены проверки `ToolKind.isPickaxe`
  из `canStartToggle` и `handleCost`; стойка живёт на оплате чакры, а `OreVeinEvents` по-прежнему
  проверяет кирку при каждом блоке жилы. Обновлены описания в `en_us`/`ru_ru` и очередь
  `notes/WEBChanges.md`.
- Проверка: изменённые классы скомпилированы `javac`, `verify_all.py` 14/14 PASS; сборка/игра — за
  владельцем.
