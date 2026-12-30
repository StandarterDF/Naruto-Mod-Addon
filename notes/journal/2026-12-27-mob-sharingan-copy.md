# Мобы с Шаринганом копируют техники игрока (27.12.2026)

Шарингановые мобы теперь запоминают техники, которые игрок кастует у них на глазах
или которыми в них попадает снаряд, и могут отправить их обратно.

## Как работает

- **Наблюдение.** `util/TechniqueDamage#run` после успешного `performServer` зовёт
  `MobCopyArts#onPlayerCast`. Все живые мобы с Шаринганом (обычный или Мангекё) в радиусе
  **24 блоков** и с прямой видимостью кастера запоминают путь техники. Тоглы (стойки) не
  копируются. Попадание снаряда игрока дополнительно учит технику через
  `MobJutsuEvents#onLivingHurt` → `MobCopyArts#onPlayerProjectileHit` (шар огня, водяная
  пуля, Расенсюрикен и прочие снаряды с известным путём).
- **Глаз.** Если Шаринган моба ещё закрыт, `MobArts#openEyeForCopy` открывает его
  (10 чакры, те же теги и КД, что у `maintainEye`), чтобы техника не терялась из-за
  того, что цель ещё не успела попасть в `getTarget()`.
- **Режимы.** Техника запоминается только если её требование из `ComboGroup#requiredFor`
  либо отсутствует, либо моб этим режимом обладает: `sharingan` — Шаринган/Мангекё,
  `eight_gates` — есть уровень врат, `susanoo` — Мангекё с Сусано. Тенсейган, Риннеган,
  Дхарма-глаз, Сенриган, Шесть Путей, плащи, Сага и `no_eye` не запоминаются никогда.
  Требование Шарингана проверяется и в момент ответного каста (глаз должен быть открыт).
- **Память.** До **5** последних техник в `persistentData` моба (`narutoaddon:mob_learned_techniques`),
  каждая живёт **600 тиков** (30 с). Повторный каст обновляет срок.
- **Ответ.** `MobArts#chooseAndCast` сначала вызывает `MobCopyArts#tryCastCopied`: берётся
  самая свежая выученная техника, готовая по своему КД (160 тиков) и общему КД (60 тиков).
  Реализованы ответы для: `fireball`, `water_bullet`, `rasengan`, `rasenshuriken`,
  `shuriken_shadow`, `flame_wave`, `water_wave`, пять дыханий, `genjutsu`, `player_genjutsu`,
  `kurai`, `suggestion`, `chakra_trail`, `illusory_double`, `shadow_clone`,
  `multi_shadow_clone`, `substitution`, `henge`, `chakra_shield`, `chakra_dash`,
  `amaterasu`, `kagutsuchi`, `tsukuyomi`, `kotoamatsukami`, `susanoo`, `susanoo_kagutsuchi`,
  `kamui`, `shadow_grab`, `kirin`. Иллюзорный двойник создаёт копию моба с тегами
  `IllusoryDoubleAbility` (1 HP, 200 тиков, без клон-чармов); Расенган — ближний удар;
  Расенсюрикен и шар огня летят настоящими снарядами с владельцем-мобом.
- **Файлы:** новый `util/MobCopyArts.java`; `util/MobArts.java` (вызов в `chooseAndCast`,
  `openEyeForCopy`, видимость хелперов для пакета), `util/TechniqueDamage.java`,
  `events/MobJutsuEvents.java`.

## Проверка

- Изменённые и новые классы скомпилированы `javac` (JDK 17) — exit 0.
- `.\.venv\Scripts\python.exe .opencode/skills/verify-naruto-change/scripts/verify_all.py` — exit 0.
- В игре проверить: Шаринган-моб в 24 блоках копирует иллюзорного двойника/Расенсюрикен/шар
  огня и отвечает ими; техники Тенсейгана/Риннегана не копируются; попадание снаряда
  с дальней дистанции тоже запоминается.
