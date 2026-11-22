# Друзья (`friends`)

> Часть разбитого справочника (бывший `AGENT_NOTES.md`). Индекс — `notes/README.md`.

Двусторонний договор между игроками: техники мода не задевают друга, а клоны кастера считают друзей
своими. Хранится **в мире**, а не в данных игрока.

| Что | Где |
| --- | --- |
| Хранилище | `friends/FriendsSavedData.java` — `SavedData` (`narutomod_friends`), дружбы, запросы с метками времени, запомненные имена |
| Единая точка правды | `friends/Friends.java` — `playerId`, `areFriends`, `isOwnSide`, `isTechniqueDamage`, `onLogin`, `sendState`, `notify` |
| Действия | `network/c2s/ServerFriendActionPacket.java` — REQUEST / ACCEPT / DECLINE / REMOVE / CANCEL, вся проверка на сервере |
| Синк и уведомления | `ClientboundFriendsPacket` (три списка), `ClientboundFriendNoticePacket` (запрос/ответ) |
| Клиент | `client/ClientFriendsData.java`, `client/gui/FriendsScreen.java` (кнопка «Друзья» внизу справа в `SkillTreeScreen`) |
| События | `events/FriendEvents.java` — `PlayerLoggedInEvent` + страховка `LivingHurtEvent` |

* **Данные в мире, а не в игроке.** `FriendsSavedData` лежит в `server.overworld().getDataStorage()`,
  поэтому удаление из друзей доходит до офлайн-игрока, а запрос, отправленный офлайн, ждёт его входа.
  `Friends.data(Level)` на клиенте всегда `null` — там `areFriends` честно возвращает `false`.
* **Кто «свой».** `Friends#playerId` — это сам игрок для `Player` и владелец для `ShadowCloneEntity`;
  у мобов, стрел и мира id нет, поэтому дружба их не касается. `isOwnSide(source, candidate)` =
  «тот же», `isAlliedTo`, или друг — им фильтруют взрывы и площадные техники.
* **Клоны.** `ShadowCloneEntity#isAlliedTo` считает друзей владельца союзниками (и клонов их клонов),
  `setTarget` отказывает другу даже в самозащите, а `CloneOwnerHurtTargetGoal` /
  `CloneOwnerHurtByTargetGoal` / `CloneDefendOwnerGoal` пропускают друга отдельной проверкой.
* **Техники.** Точечные цели (`ChakraSever`, `UniversalForce`, `Rotation`, `ChakraThread`, `Amaterasu`,
  `Kamui`) спрашивают `Friends.areFriends` в своих `isValidTarget`/`canAffect`; площадные
  (`BreathCone`, `Rasengan`, `Kirin`, `ChibakuTenseiEntity`, `RasenshurikenJutsuEntity`) — в фильтре
  целей (Кирин — через `isOwnSide`, см. ниже); взрывы — `ExplosionEvents` через `isOwnSide`. Страховка `FriendEvents#onLivingHurt` отменяет
  урон клона по другу и урон техники мода между друзьями, но **не** обычный удар игрока.
* **Кирин бил по своим и не давал опыта.** Две отдельные ошибки в `KirinAbility`:
  фильтр целей звал `caster.isAlliedTo(target)` — проверка идёт **от игрока к цели**, поэтому клон
  (`ShadowCloneEntity#isAlliedTo` переопределён только в сторону владельца) и питомец под неё не
  попадали; теперь `Friends.isOwnSide(caster, target)`, как во всех площадных техниках. Второе: урон
  шёл `damageSources().lightningBolt()` **без атакующего**, а ванильный опыт капает только с игрока в
  kill credit (`KillCreditEvents` закрывает лишь клонов/марионеток) — отсюда ноль опыта и чужая
  смерть. Заведён свой тип `NarutoDamageTypes.KIRIN` (`data/narutoaddon/damage_type/kirin.json`,
  `message_id = narutomod.kirin`, строки `death.attack.narutomod.kirin[.player]`), урон несёт кастера,
  и он же остаётся в кредите на болт, который добивает цель в следующие пару тиков. Плюс сам ванильный
  болт бьёт всё в радиусе 3 блоков (кастер и клоны рядом с целью), поэтому при своём в этой зоне болт
  спавнится `setVisualOnly(true)` — без урона и поджога, цель всё равно получает урон техники.
* **Правило опыта за технику.** Ванильный XP за убийство выдаётся только пока у жертвы живёт
  `lastHurtByPlayerTime` (устанавливается на 100 тиков ударом, чей `DamageSource` несёт игрока;
  `LivingEntity#die` → `dropExperience`). Поэтому урон «магией без атакующего»
  (`caster.damageSources().magic()`, `lightningBolt()`, `drown()`) убийство не засчитывает: нет ни
  опыта, ни достижений, ни kill credit. `KillCreditEvents` спасает только случай, когда кредит есть и
  это клон/марионетка. Тот же 100-тиковый запас кредита означает, что «добивочный» урон в том же
  ударе (стена врат, плащ, стихийная кромка, вторая половина павлина) кредит уже имеет; для надёжности
  `KillCredit.credit` теперь стоит и прямо перед этими ударами.
  Для одиночных источников, которые бьют сами по себе, есть `util/KillCredit#credit(caster, victim)` —
  ставит `setLastHurtByPlayer` перед `hurt` и **не меняет тип урона** (теги, сообщения о смерти и все
  хуки, которые узнают тип, остаются как были). Проставлено: хвост чакра-плаща, кнут хвостатого,
  руки совершенного плаща, свип треснувшей печати, костяные пули, Цукуёми, аура Инь-Ян, водяное
  дыхание (drown), Киба (доп. цели + `isOwnSide` в фильтре — там была та же односторонняя проверка,
  что в Кирине), Кабуто-вари, удар лимба, взрыв тренировочных грузов, ответный разряд молнии,
  кровавый ритуал Хидана.
  **Кровотечения и нить Нуибари** бьют анонимной магией уже после удара, поэтому владелец пишется на
  жертву в момент наложения: `CamelliaDanceAbility.BLEED_BY_TAG` (ставят `ClanTechniqueEvents`,
  `BleedingBladeAbility`, `TravellingArcEntity`) и `NuibariItem.THREAD_BY_TAG` (ставит `NuibariItem`).
  В тике (`KenjutsuTaijutsuEvents#onLivingTick`, `NuibariEvents#onLivingTick`) владелец читается и
  кредитуется перед `hurt`, а тег снимается вместе с меткой. Раньше 60–100 тиков кровотечения
  доживали до конца кредита (`lastHurtByPlayerTime` тикает вниз), и добивающий тик опыта не давал.
  Осталась только «чужая» магия без владельца: `GravityWell` без кастера (колодец пережил выход из
  игры) и `DharmaCubeEntity` без владельца — кредитовать некого.
* **Запросы не истекают** и разрешают имя сначала среди онлайн-игроков, потом через
  `MinecraftServer#getProfileCache`. Имени, которого сервер не видел, ответить нечем —
  `naruto.friends.fail.unknown`. Запрос игроку, который уже запросил тебя, сразу становится дружбой.
* **UI.** `FriendsScreen` — одна прокручиваемая страница с тремя списками; действия нарисованы
  кликабельными словами (`Hit`), потому что строки скроллятся, а виджеты — нет. Экран ничего не
  решает: клик — это только пакет, а список перерисовывается из `ClientFriendsData` после ответа
  сервера. Входящий запрос показывает `SystemToast` + строка в чате, чтобы его было видно с закрытым
  меню.
* **Конфиг:** `[server.friends] friendsEnabled` (по умолчанию `true`). Выключение прячет механику, но
  записи не стирает.
