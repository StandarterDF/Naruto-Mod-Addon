# Отладочные команды (`/naruto debug`)

> Часть разбитого справочника (бывший `AGENT_NOTES.md`). Индекс — `notes/README.md`.

`commands/NarutoDebugCommand.java` — операторский набор (permission level 2, как `/give`), чтобы
проверять поздние техники в чистом мире без гринда. Регистрируется из `NarutoCommands#register`
рядом с `/jutsu`. Всё общение — через `commands.narutomod.debug.*` (en/ru), хардкода строк нет.

| Команда | Что делает |
| --- | --- |
| `points <N>` / `points all` | очки навыка; `all` считает **полную стоимость дерева** из `Skill#cost` (не хардкод 5948) |
| `unlock <узел>` / `unlock all` | открыть узел по пути (`SkillTree.byPath`) или всё дерево + все свитки |
| `resetskills` | `SkillData#reset` — узлы, свитки и очки |
| `mastery <техника> <касты>` / `mastery all max` | `MasteryData#setCasts`; `max` = 1000 кастов (≈0.998 на кривой) |
| `masteryspeed <множитель>` / `masteryspeed reset` | `Mastery#setGainMultiplier` — множитель на **все будущие** начисления освоения; без аргумента показывает текущий, `reset` = 1, `0` замораживает. На уже накопленное не влияет, в сейв не пишется |
| `refill` | чакра/стамина/сенин-мана в максимум; щит, врата, «второе дыхание» сняты |
| `ninja` | переключает `setIsNinja` |
| `scrolls` | `Skill#requiresScroll` + `kirin` (тот самый `AbilityUnlocks#SCROLL_ONLY`) |
| `cooldowns` | чистит `INinjaData#getCooldownEvents()` |
| `state` | read-only сводка: чакра/стамина, оба набора стоек (аддон и база), состояние глаз и режимов, текущий канал, временные окна, руки (`NarutoDebugCommand.java:114,337–363`). Быстро понять, почему стойка не выключается |
| `untoggle` | принудительно завершает все активные стойки через их `handleAbilityEnded` (`:119,289`), прогресс не трогает |
| `curios` | что реально видит слой Curios (`CuriosCompat.describe`) плюс `batteryStored/batteryTotal` (`:123–134`) |
| `boss <milestone> <player>` | выдать игроку персональный майлстоун (`claimBossMilestone`, `:472–482`); варианты подсказывает `ProgressionRules.KNOWN_BOSS_MILESTONES` (`:136–141`) |

Добавляешь команду — держи её под тем же `.requires(hasPermission(2))` на корне `debug`: проверка
одна на всё поддерево, а не на каждой ветке.

Рядом с `debug` на том же корне `/naruto` висит **не** операторская `menuclick`
(`commands/MenuClickCommand.java`, `MenuClickCommand#node()`, без permission-gate) — переключатель
кликов в меню J для самого игрока: `menuclick` без аргумента переворачивает флаг, `on`/`off` ставят
явно. Флаг — `NinjaData#isMenuClickAll` (NBT-тег `menuClickAll`, входит в снимок serializeSyncNBT; `@Sync` не работает), поэтому
клиент сразу знает, какие строки кликабельны. С ним `JutsuScreen#isClickable` = «изучена и
(контролируема ИЛИ включён clickAll)»: ЛКМ кастует любую технику, ПКМ по-прежнему работает только у
`isMenuControllable` (у одиночного каста нечего «отключать», и подсказка про ПКМ у него не рисуется).
