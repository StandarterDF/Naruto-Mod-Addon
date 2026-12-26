# Краш пассивных масок Хенге и слуг без ATTACK_DAMAGE (26.12.2026)

* Симптом: `IllegalArgumentException: Can't find attribute minecraft:generic.attack_damage`
  в `Mob#doHurtTarget` из `MeleeAttackGoal#checkAndPerformAttack`; сервер падал на тике овцы
  (и любой другой пассивной маски/слуги), дошедшей до цели.
* Причина: ванильные `Sheep`/`Cow`/`Pig`/`Chicken`/`Villager` не регистрируют
  `ATTACK_DAMAGE`, а `MobArts.startHenge` и `ImpureSummonAI.ensureGoals` вешали на них
  обычный `MeleeAttackGoal`.
* Исправление: добавлен `entity/ai/SafeMeleeAttackGoal` — наследник `MeleeAttackGoal`,
  который оставляет ванильный путь/КД, но наносит удар через `LivingEntity#hurt` с уроном
  из `ATTACK_DAMAGE`, если атрибут есть, иначе с запасным уроном.
* Хенге передаёт в запас урон оригинального моба (при отсутствии — `2.0`), так что маска
  бьёт как тот, кем был моб. Пассивный призыв получает `2.0`.
* Затронуты: `util/MobArts` (`startHenge`), `entity/ai/ImpureSummonAI` (`ensureGoals`).
  Старые заметки про `MeleeAttackGoal` у хенге и слуг обновлены.
