package com.sekwah.narutoaddon.commands;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.jutsus.EightGatesAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.AddonNinjaData;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.client.renderer.ModeAura;
import com.sekwah.narutoaddon.network.AddonDataSync;
import com.sekwah.narutoaddon.network.MobAuraBroadcast;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.ai.WorkerTrace;
import com.sekwah.narutoaddon.progression.ProgressionRules;
import com.sekwah.narutoaddon.registries.NarutoRegistries;
import com.sekwah.narutoaddon.skills.Skill;
import com.sekwah.narutoaddon.skills.SkillTree;
import com.sekwah.narutoaddon.util.ModeStepAssist;
import com.sekwah.narutoaddon.util.MobArts;
import com.sekwah.narutoaddon.util.Targeting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Operator-only testing commands, under {@code /naruto debug}.
 *
 * <p>The mod has a lot of progression - a 169 node skill tree, scrolls, per-technique mastery - and
 * checking a single late-game technique in a fresh world used to mean grinding for it first. These
 * commands let the person testing (or the server owner on their own world) skip that: hand out
 * points, open the whole tree, set mastery, refill the pools and drop every cooldown.</p>
 *
 * <p>Presets save and restore a character's progression, not the character's full player NBT. Loading
 * one deliberately leaves health, current chakra/stamina, inventory, supply chest and cooldowns
 * alone, so a test build can be reused without replacing the tester's live body or belongings.</p>
 *
 * <p>World-editing commands (points, unlock, refill, presets...) stay gated at permission level 2,
 * the vanilla "cheat/op" level. That is deliberate: these are shortcuts, not gameplay, so a normal
 * ninja must not be able to walk up and open the entire tree. The clone diagnostics
 * ({@code /naruto debug clonelog} and {@code /naruto debug clones}, plus their legacy
 * {@code workerlog}/{@code workers} aliases) are intentionally public: players may turn the
 * log-only clone trace on so bugs can be captured from {@code latest.log} without needing an
 * operator.</p>
 */
public final class NarutoDebugCommand {

    private static final Logger LOGGER = LoggerFactory.getLogger("narutoaddon");

    /** Vanilla op/cheat permission for the world-editing debug branches. */
    private static final Predicate<CommandSourceStack> OP = source -> source.hasPermission(2);

    /** Casts that put a technique at effectively full mastery on the default curve (0.998+). */
    private static final int MAX_CASTS = 1000;

    private NarutoDebugCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> debug = Commands.literal("debug");

        debug.then(Commands.literal("points").requires(OP)
                .then(Commands.literal("all").executes(NarutoDebugCommand::grantAllPoints))
                .then(Commands.argument("amount", IntegerArgumentType.integer(1))
                        .executes(ctx -> grantPoints(ctx, IntegerArgumentType.getInteger(ctx, "amount")))));

        debug.then(Commands.literal("unlock").requires(OP)
                .then(Commands.literal("all").executes(NarutoDebugCommand::unlockAll))
                .then(Commands.argument("node", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                Skill.all().stream().map(Skill::path), builder))
                        .executes(NarutoDebugCommand::unlockOne)));

        debug.then(Commands.literal("resetskills").requires(OP)
                .executes(NarutoDebugCommand::resetSkills));

        debug.then(Commands.literal("mastery").requires(OP)
                .then(Commands.literal("all")
                        .then(Commands.literal("max").executes(ctx -> setAllMastery(ctx, MAX_CASTS))))
                .then(Commands.argument("technique", ResourceLocationArgument.id())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggestResource(
                                NarutoRegistries.ABILITIES.getKeys(), builder))
                        .then(Commands.literal("max")
                                .executes(ctx -> setMastery(ctx, MAX_CASTS)))
                        .then(Commands.argument("casts", IntegerArgumentType.integer(0))
                                .executes(ctx -> setMastery(ctx,
                                        IntegerArgumentType.getInteger(ctx, "casts"))))));

        // Pace control for testing: the real curve is slow on purpose, which makes it hard to judge
        // what a technique feels like at the far end without playing for hours first.
        debug.then(Commands.literal("masteryspeed").requires(OP)
                .executes(NarutoDebugCommand::showMasterySpeed)
                .then(Commands.literal("reset").executes(ctx -> setMasterySpeed(ctx, 1.0f)))
                .then(Commands.argument("multiplier", FloatArgumentType.floatArg(0.0f, 1000.0f))
                        .executes(ctx -> setMasterySpeed(ctx,
                                FloatArgumentType.getFloat(ctx, "multiplier")))));

        debug.then(Commands.literal("refill").requires(OP).executes(NarutoDebugCommand::refill));

        debug.then(Commands.literal("ninja").requires(OP).executes(NarutoDebugCommand::toggleNinja));

        debug.then(Commands.literal("scrolls").requires(OP).executes(NarutoDebugCommand::learnScrolls));

        debug.then(Commands.literal("cooldowns").requires(OP)
                .executes(NarutoDebugCommand::clearCooldowns));

        // The bomb's griefing switch: safe by default, an operator's word to arm it.
        debug.then(Commands.literal("bomb").requires(OP)
                .executes(NarutoDebugCommand::showBomb)
                .then(Commands.literal("grief").executes(ctx -> setBomb(ctx, true)))
                .then(Commands.literal("safe").executes(ctx -> setBomb(ctx, false))));

        // Test-module controls for mobs using jutsu: runtime on/off (config is only the default),
        // the per-player play-time skip (jump straight to the two-hour chance ceiling) and status.
        debug.then(Commands.literal("mobjutsu").requires(OP)
                .executes(NarutoDebugCommand::showMobJutsu)
                .then(Commands.literal("on").executes(ctx -> setMobJutsu(ctx, true)))
                .then(Commands.literal("off").executes(ctx -> setMobJutsu(ctx, false)))
                .then(Commands.literal("skip").executes(NarutoDebugCommand::skipMobJutsuTimer)));

        // Visual stance override for aura testing: puts any ModeAura on the mob under the crosshair
        // and hands the code to everyone already tracking it. Purely cosmetic; the mob's own style
        // and techniques are untouched, and "none" clears the override.
        debug.then(Commands.literal("mobaura").requires(OP)
                .then(Commands.argument("aura", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                ModeAura.names(), builder))
                        .executes(NarutoDebugCommand::setMobAura)));

        debug.then(Commands.literal("frienddamage").requires(OP)
                .executes(NarutoDebugCommand::showFriendDamage)
                .then(Commands.argument("percent", FloatArgumentType.floatArg(0.0f, 100.0f))
                        .executes(ctx -> setFriendDamage(ctx,
                                FloatArgumentType.getFloat(ctx, "percent")))));

        // Clone AI diagnostics: public, because the trace is log-only by default and any player
        // may need to capture a bug. clonelog is the new name; workerlog stays as a legacy alias.
        debug.then(cloneLogNode("clonelog"));
        debug.then(cloneLogNode("workerlog"));
        debug.then(Commands.literal("clones").executes(NarutoDebugCommand::dumpWorkers));
        debug.then(Commands.literal("workers").executes(NarutoDebugCommand::dumpWorkers));

        // "Why is this stance still running?" in one line per group: the toggle sets, the eyes and
        // the timed windows a stance gate reads. Read-only, so it is safe to run mid-fight.
        debug.then(Commands.literal("state").requires(OP).executes(NarutoDebugCommand::dumpState));

        // The escape hatch for a stuck stance: ends every running toggle through its own
        // handleAbilityEnded, so a pinned body, a camera that will not come home or a cloak that
        // will not drop are all let go at once without touching progression.
        debug.then(Commands.literal("untoggle").requires(OP)
                .executes(NarutoDebugCommand::endAllToggles));

        // Curios is optional and reached reflectively, so a broken or empty slot list is hard to
        // tell apart from a missing mod. This prints what the compat layer actually sees.
        debug.then(Commands.literal("curios").requires(OP).executes(ctx -> {
            ServerPlayer player = ctx.getSource().getPlayerOrException();
            for (String line : com.sekwah.narutoaddon.compat.CuriosCompat.describe(player)) {
                player.sendSystemMessage(Component.literal(line));
            }
            // Refreshed from the live stacks every server tick before the sync snapshot, so these
            // are the very numbers the combined chakra bar is drawing from.
            INinjaData data = data(ctx);
            player.sendSystemMessage(Component.translatable("commands.narutomod.debug.battery",
                    data.getBatteryStored(), data.getBatteryTotal()));
            return Command.SINGLE_SUCCESS;
        }));

        // The Dharma room is derived from the name, so two casters never share a box. This prints
        // where the player's own room is and whether the current position is inside it.
        debug.then(Commands.literal("dharma").requires(OP).executes(ctx -> {
            ServerPlayer player = ctx.getSource().getPlayerOrException();
            String name = player.getGameProfile().getName();
            int cellX = com.sekwah.narutoaddon.world.DharmaCells.cellX(name);
            int cellZ = com.sekwah.narutoaddon.world.DharmaCells.cellZ(name);
            int originX = com.sekwah.narutoaddon.world.DharmaCells.originX(name);
            int originZ = com.sekwah.narutoaddon.world.DharmaCells.originZ(name);
            boolean inside = com.sekwah.narutoaddon.world.DharmaCells.insideOwnRoom(
                    name, player.getX(), player.getY(), player.getZ());
            player.sendSystemMessage(Component.literal(
                    "dharma room for '" + name + "': cell(" + cellX + "," + cellZ + ")"
                            + " origin(" + originX + ", " + originZ + ")"
                            + " arrival(" + com.sekwah.narutoaddon.world.DharmaCells.arrivalX(name)
                            + ", " + com.sekwah.narutoaddon.world.DharmaCells.arrivalZ(name) + ")"
                            + " inside=" + inside));
            return Command.SINGLE_SUCCESS;
        }));

        debug.then(Commands.literal("boss").requires(OP)
                .then(Commands.argument("milestone", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                ProgressionRules.KNOWN_BOSS_MILESTONES, builder))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(NarutoDebugCommand::claimBossMilestone))));

        // Progression snapshots live in config rather than a world save, so the same test character
        // can be restored after switching worlds. Save overwrites; update refuses to create a file.
        debug.then(Commands.literal("preset").requires(OP)
                .then(Commands.literal("save")
                        .executes(ctx -> savePreset(ctx, PresetStore.DEFAULT_NAME))
                        .then(presetNameArgument().executes(ctx -> savePreset(ctx,
                                StringArgumentType.getString(ctx, "name")))))
                .then(Commands.literal("update")
                        .executes(ctx -> updatePreset(ctx, PresetStore.DEFAULT_NAME))
                        .then(presetNameArgument().executes(ctx -> updatePreset(ctx,
                                StringArgumentType.getString(ctx, "name")))))
                .then(Commands.literal("load")
                        .executes(ctx -> loadPreset(ctx, PresetStore.DEFAULT_NAME))
                        .then(presetNameArgument().executes(ctx -> loadPreset(ctx,
                                StringArgumentType.getString(ctx, "name")))))
                .then(Commands.literal("delete")
                        .executes(ctx -> deletePreset(ctx, PresetStore.DEFAULT_NAME))
                        .then(presetNameArgument().executes(ctx -> deletePreset(ctx,
                                StringArgumentType.getString(ctx, "name")))))
                .then(Commands.literal("list").executes(NarutoDebugCommand::listPresets)));

        dispatcher.register(Commands.literal("naruto").then(debug).then(MenuClickCommand.node()));
    }

    private static int showMobJutsu(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.narutoaddon.mobjutsu.status",
                NarutoConfig.mobJutsuEnabled ? "ON" : "OFF",
                com.sekwah.narutoaddon.util.MobJutsuProgress.describe(player)), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int setMobJutsu(CommandContext<CommandSourceStack> ctx, boolean enabled) {
        NarutoConfig.setMobJutsuEnabled(enabled);
        ctx.getSource().sendSuccess(() -> Component.translatable(
                enabled ? "commands.narutoaddon.mobjutsu.on" : "commands.narutoaddon.mobjutsu.off"), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int skipMobJutsuTimer(CommandContext<CommandSourceStack> ctx)
            throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        com.sekwah.narutoaddon.util.MobJutsuProgress.skipTimer(player);
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.narutoaddon.mobjutsu.skip"), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int setMobAura(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        String raw = StringArgumentType.getString(ctx, "aura");
        int code = ModeAura.codeOfName(raw);
        if (code < 0) {
            ctx.getSource().sendFailure(Component.translatable(
                    "commands.narutoaddon.mobaura.invalid", raw));
            return 0;
        }
        Entity seen = Targeting.lookedAtEntity(player, 32.0d);
        if (!(seen instanceof Mob mob) || mob instanceof ShadowCloneEntity) {
            ctx.getSource().sendFailure(Component.translatable(
                    "commands.narutoaddon.mobaura.no_target"));
            return 0;
        }
        MobArts.setDebugAura(mob, code);
        MobAuraBroadcast.resend(mob);
        if (code == ModeAura.NONE) {
            ctx.getSource().sendSuccess(() -> Component.translatable(
                    "commands.narutoaddon.mobaura.cleared", mob.getDisplayName()), true);
        } else {
            ctx.getSource().sendSuccess(() -> Component.translatable(
                    "commands.narutoaddon.mobaura.set", ModeAura.nameOf(code), mob.getDisplayName()),
                    true);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int showFriendDamage(CommandContext<CommandSourceStack> ctx) {
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.narutomod.debug.frienddamage.show",
                formatPercent(NarutoConfig.friendlyDamagePercent)), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int setFriendDamage(CommandContext<CommandSourceStack> ctx, float percent) {
        NarutoConfig.setFriendlyDamagePercent(percent);
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.narutomod.debug.frienddamage.set",
                formatPercent(NarutoConfig.friendlyDamagePercent)), true);
        return Command.SINGLE_SUCCESS;
    }

    /** Formats a share percentage without locale dependent decimal commas or needless zeros. */
    private static String formatPercent(float percent) {
        if (percent == Math.round(percent)) {
            return Integer.toString(Math.round(percent));
        }
        String text = String.format(java.util.Locale.ROOT, "%.2f", percent);
        while (text.endsWith("0")) {
            text = text.substring(0, text.length() - 1);
        }
        return text.endsWith(".") ? text.substring(0, text.length() - 1) : text;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> cloneLogNode(String name) {
        return Commands.literal(name)
                .executes(NarutoDebugCommand::showWorkerLog)
                .then(Commands.literal("on").executes(ctx -> setWorkerLog(ctx, true)))
                .then(Commands.literal("off").executes(ctx -> setWorkerLog(ctx, false)));
    }

    private static int grantPoints(CommandContext<CommandSourceStack> ctx, int amount)
            throws CommandSyntaxException {
        INinjaData data = data(ctx);
        data.getSkillData().addPoints(amount);
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.narutomod.debug.points.added", amount), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int grantAllPoints(CommandContext<CommandSourceStack> ctx)
            throws CommandSyntaxException {
        int total = totalTreeCost();
        INinjaData data = data(ctx);
        data.getSkillData().addPoints(total);
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.narutomod.debug.points.all", total), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int unlockOne(CommandContext<CommandSourceStack> ctx)
            throws CommandSyntaxException {
        String path = StringArgumentType.getString(ctx, "node");
        Skill skill = SkillTree.byPath(path);
        if (skill == null) {
            ctx.getSource().sendFailure(Component.translatable(
                    "commands.narutomod.debug.unlock.unknown", path));
            return 0;
        }
        data(ctx).getSkillData().unlock(skill.id());
        try {
            ServerPlayer player = ctx.getSource().getPlayerOrException();
            AddonDataSync.send(player);
        } catch (CommandSyntaxException ignored) {
        }
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.narutomod.debug.unlock.one", path), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int unlockAll(CommandContext<CommandSourceStack> ctx)
            throws CommandSyntaxException {
        INinjaData data = data(ctx);
        List<Skill> skills = Skill.all();
        for (Skill skill : skills) {
            data.getSkillData().unlock(skill.id());
        }
        int scrolls = learnEveryScroll(data);
        try {
            ServerPlayer player = ctx.getSource().getPlayerOrException();
            AddonDataSync.send(player);
        } catch (CommandSyntaxException ignored) {
        }
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.narutomod.debug.unlock.all", skills.size(), scrolls), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int resetSkills(CommandContext<CommandSourceStack> ctx)
            throws CommandSyntaxException {
        data(ctx).getSkillData().reset();
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.narutomod.debug.reset.skills"), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int setMastery(CommandContext<CommandSourceStack> ctx, int casts)
            throws CommandSyntaxException {
        ResourceLocation technique = ResourceLocationArgument.getId(ctx, "technique");
        data(ctx).getMasteryData().setCasts(technique, casts);
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.narutomod.debug.mastery.one", technique.toString(), casts), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int setAllMastery(CommandContext<CommandSourceStack> ctx, int casts)
            throws CommandSyntaxException {
        INinjaData data = data(ctx);
        Set<ResourceLocation> techniques = NarutoRegistries.ABILITIES.getKeys();
        for (ResourceLocation technique : techniques) {
            data.getMasteryData().setCasts(technique, casts);
        }
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.narutomod.debug.mastery.all", techniques.size(), casts), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int showMasterySpeed(CommandContext<CommandSourceStack> ctx) {
        float speed = Mastery.gainMultiplier();
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.narutomod.debug.masteryspeed.show", formatSpeed(speed)), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int setMasterySpeed(CommandContext<CommandSourceStack> ctx, float multiplier) {
        Mastery.setGainMultiplier(multiplier);
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.narutomod.debug.masteryspeed.set", formatSpeed(multiplier)), true);
        return Command.SINGLE_SUCCESS;
    }

    /** Whole multipliers read as "3", fractions as "0.25", without locale dependent decimal commas. */
    private static String formatSpeed(float multiplier) {
        if (multiplier == Math.round(multiplier)) {
            return Integer.toString(Math.round(multiplier));
        }
        return String.format(java.util.Locale.ROOT, "%.2f", multiplier);
    }

    private static int refill(CommandContext<CommandSourceStack> ctx)
            throws CommandSyntaxException {
        INinjaData data = data(ctx);
        data.setChakra(data.getMaxChakra());
        data.setStamina(data.getMaxStamina());
        data.setSeninMana(data.getMaxSeninMana());
        // The shield is a pool of armour points spent before health, and the gates drain health for
        // as long as they stay open; neither is "full" after a refill, so both are cleared instead.
        // Closing through the ability also drops its effects, damage modifier and session clock;
        // a bare setGateCount(0) left all three behind until the next gate tick.
        data.setShieldPoints(0f);
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        EightGatesAbility.close(player, data);
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.narutomod.debug.refill"), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int toggleNinja(CommandContext<CommandSourceStack> ctx)
            throws CommandSyntaxException {
        INinjaData data = data(ctx);
        boolean enable = !data.isNinjaModeEnabled();
        data.setIsNinja(enable);
        ctx.getSource().sendSuccess(() -> Component.translatable(enable
                ? "commands.narutomod.debug.ninja.on"
                : "commands.narutomod.debug.ninja.off"), true);
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Ends every stance currently running, through {@link ToggleState#deactivate} so each one gives
     * back what it took (a pinned body, a borrowed camera, a size, a cloak). This is the way out of
     * a stance that outlived the circumstances it was cast in - the classic case being a kick that
     * left a toggle in the set with nothing left to end it.
     */
    private static int endAllToggles(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        INinjaData data = data(ctx);
        java.util.Set<ResourceLocation> running =
                new java.util.LinkedHashSet<>(ToggleState.activeToggles(data));
        int ended = 0;
        for (ResourceLocation id : running) {
            Ability ability = NarutoAbilities.byId(id);
            if (ability == null) {
                // A stale key from a technique that no longer exists: just drop it.
                ToggleState.clear(data, id);
                continue;
            }
            ToggleState.deactivate(player, data, ability);
            ended++;
        }
        // Push the now-empty sets to the client so its own stance state (the freecam camera, the
        // sage bar, the phasing body) clears in the same moment.
        AddonDataSync.send(player);
        final int count = ended;
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.narutomod.debug.untoggle", count), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int learnScrolls(CommandContext<CommandSourceStack> ctx)
            throws CommandSyntaxException {
        int learned = learnEveryScroll(data(ctx));
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.narutomod.debug.scrolls", learned), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int clearCooldowns(CommandContext<CommandSourceStack> ctx)
            throws CommandSyntaxException {
        INinjaData data = data(ctx);
        int cleared = data.getCooldownEvents().size();
        data.getCooldownEvents().clear();
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.narutomod.debug.cooldowns", cleared), true);
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Prints everything a stance gate reads: both toggle sets, the state of every eye and stance,
     * the running channel and the timed marks left on the player. One command instead of guessing
     * which set a toggle ended up in.
     */
    private static int dumpState(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .orElseThrow(() -> new IllegalStateException("Player is missing ninja data"));
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal("== narutoaddon state =="));
        lines.add(Component.literal("chakra " + data.getChakra() + "/" + data.getMaxChakra()
                + "  stamina " + data.getStamina() + "/" + data.getMaxStamina()));
        lines.add(Component.literal("toggle set (addon): " + keys(
                data.getToggleAbilityData().getAbilitiesHashSet())));
        Set<ResourceLocation> baseToggles = data instanceof AddonNinjaData adapter
                ? adapter.getBase().getToggleAbilityData().getAbilitiesHashSet()
                : null;
        lines.add(Component.literal("toggle set (base):  "
                + (baseToggles == null ? "<none>" : keys(baseToggles))));
        lines.add(Component.literal("eyes: " + states(data, EYES)));
        lines.add(Component.literal("stances: " + states(data, STANCES)));
        ResourceLocation gatesId = NarutoAbilities.EIGHT_GATES.getId();
        lines.add(Component.literal("gates: open=" + data.getGateCount()
                + " cap=" + ProgressionRules.maxGates(data)
                + " own=" + Math.round(Mastery.rawLevel(data, gatesId) * 100f) + "%"
                + " effective=" + Math.round(Mastery.level(data, gatesId) * 100f) + "%"
                + " caps(mastery=" + ProgressionRules.masteryCap(data)
                + ", training=" + ProgressionRules.trainingCap(data)
                + ", boss=" + ProgressionRules.bossCap(data)
                + (data.isLegacyProgression() ? ", legacy=" + data.getLegacyGateCap() : "") + ")"));
        ResourceLocation channel = data.getCurrentlyChanneledAbility();
        lines.add(Component.literal("channel: " + (channel == null ? "none" : channel.toString())));
        lines.add(Component.literal("windows: " + windows(player, data)));
        lines.add(Component.literal(ModeStepAssist.debugLine(player, data)));
        lines.add(Component.literal("hands: main=" + player.getMainHandItem().getItem()
                + " using=" + player.isUsingItem()));
        for (Component line : lines) {
            ctx.getSource().sendSuccess(() -> line, false);
        }
        return Command.SINGLE_SUCCESS;
    }

    /** Eyes whose open state decides whether their branch techniques may run. */
    private static final String[][] EYES = {
            {"sharingan", "narutoaddon:sharingan"},
            {"byakugan", "narutoaddon:byakugan"},
            {"senrigan", "narutoaddon:senrigan"},
            {"tenseigan", "narutoaddon:tenseigan"},
            {"rinnegan", "narutoaddon:rinnegan"},
            {"dharma_eye", "narutoaddon:dharma_eye"},
            {"six_paths", "narutoaddon:six_paths_mode"},
    };

    /** Stances whose effects live in event handlers, so their toggle outliving the eye is a bug. */
    private static final String[][] STANCES = {
            {"projectile_reflect", "narutoaddon:projectile_reflect"},
            {"otsutsuki_will", "narutoaddon:otsutsuki_will"},
            {"senrigan_evasion", "narutoaddon:senrigan_evasion"},
            {"kamui_phasing", "narutoaddon:kamui_phasing"},
            {"orb_cocoon", "narutoaddon:orb_cocoon"},
            {"blade_parry", "narutoaddon:blade_parry"},
            {"palm_block", "narutoaddon:palm_block"},
            {"juken_stance", "narutoaddon:juken_stance"},
            // The two Susanoo stages are toggles like any other, and the second one is what puts
            // fire on blows: seeing which of them is in the sets tells a silent deepening apart
            // from a fire technique the caster forgot was running.
            {"susanoo", "narutoaddon:susanoo"},
            {"susanoo_kagutsuchi", "narutoaddon:susanoo_kagutsuchi"},
    };

    private static String keys(Set<ResourceLocation> ids) {
        if (ids == null || ids.isEmpty()) {
            return "<empty>";
        }
        List<String> names = new ArrayList<>();
        for (ResourceLocation id : ids) {
            names.add(id.toString());
        }
        names.sort(null);
        return String.join(", ", names);
    }

    private static String states(INinjaData data, String[][] table) {
        List<String> parts = new ArrayList<>();
        for (String[] entry : table) {
            ResourceLocation id = ResourceLocation.tryParse(entry[1]);
            parts.add(entry[0] + "=" + (ToggleState.isActive(data, id) ? "ON" : "off"));
        }
        return String.join(" ", parts);
    }

    private static String windows(ServerPlayer player, INinjaData data) {
        long now = player.level().getGameTime();
        long parry = player.getPersistentData().getLong("narutoaddon:parry_until");
        long cocoon = player.getPersistentData().getLong("narutoaddon:cocoon_until");
        // The ribs no longer carry a clock: the eye gives out on accumulated strain, so the print
        // shows the ledger against the burnout threshold and the strain-forecast of the hold.
        return "parry_until=" + (parry - now) + "t cocoon_until=" + (cocoon - now) + "t"
                + " susanoo_until=" + (player.getPersistentData().getLong(
                        com.sekwah.narutoaddon.abilities.jutsus.SusanooAbility.UNTIL_TAG) - now) + "t"
                + " susanoo_guard=" + player.getPersistentData().getFloat(
                        com.sekwah.narutoaddon.abilities.jutsus.SusanooAbility.SHIELD_TAG)
                + " susanoo_strain=" + Math.round(
                        data.getLiveModeStrainSeconds(com.sekwah.narutoaddon.abilities.jutsus.SusanooAbility.ID))
                + " susanoo_hold=" + Math.round(
                        com.sekwah.narutoaddon.abilities.jutsus.SusanooAbility.remainingHoldSeconds(player, data)) + "s"
                + " kagutsuchi_until=" + (player.getPersistentData().getLong(
                        com.sekwah.narutoaddon.abilities.jutsus.SusanooKagutsuchiAbility.UNTIL_TAG) - now) + "t"
                + " izanagi_armed=" + player.getPersistentData().getBoolean("narutomod:izanagi_armed");
    }

    private static int showBomb(CommandContext<CommandSourceStack> ctx) {
        boolean grief = NarutoConfig.tailedBallBlockDamage;
        ctx.getSource().sendSuccess(() -> Component.translatable(grief
                ? "commands.narutomod.debug.bomb.status.grief"
                : "commands.narutomod.debug.bomb.status.safe"), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int setBomb(CommandContext<CommandSourceStack> ctx, boolean grief) {
        NarutoConfig.setTailedBallBlockDamage(grief);
        ctx.getSource().sendSuccess(() -> Component.translatable(grief
                ? "commands.narutomod.debug.bomb.grief"
                : "commands.narutomod.debug.bomb.safe"), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int showWorkerLog(CommandContext<CommandSourceStack> ctx) {
        boolean enabled = NarutoConfig.workerDebugLog;
        ctx.getSource().sendSuccess(() -> Component.translatable(enabled
                ? "commands.narutomod.debug.workerlog.status.on"
                : "commands.narutomod.debug.workerlog.status.off"), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int setWorkerLog(CommandContext<CommandSourceStack> ctx, boolean enabled) {
        NarutoConfig.setWorkerDebugLog(enabled);
        ctx.getSource().sendSuccess(() -> Component.translatable(enabled
                ? "commands.narutomod.debug.workerlog.on"
                : "commands.narutomod.debug.workerlog.off"), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int dumpWorkers(CommandContext<CommandSourceStack> ctx) {
        List<ShadowCloneEntity> clones = new ArrayList<>();
        for (var level : ctx.getSource().getServer().getAllLevels()) {
            for (var entity : level.getAllEntities()) {
                if (entity instanceof ShadowCloneEntity clone) {
                    clones.add(clone);
                }
            }
        }
        clones.sort(java.util.Comparator.comparingInt(ShadowCloneEntity::getId));
        if (clones.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatable(
                    "commands.narutomod.debug.workers.empty"), false);
            return Command.SINGLE_SUCCESS;
        }
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "commands.narutomod.debug.workers.header", clones.size()), false);
        for (ShadowCloneEntity clone : clones) {
            String line = WorkerTrace.describe(clone);
            ctx.getSource().sendSuccess(() -> Component.literal(line), false);
        }
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Teaches every scroll there is: the ones the tree wants for its deepest nodes, plus the
     * scroll-only techniques that never appear on the tree at all.
     */
    private static int learnEveryScroll(INinjaData data) {
        int learned = 0;
        for (Skill skill : Skill.all()) {
            if (skill.requiresScroll() && data.getSkillData().learnScroll(skill.scrollKnowledge())) {
                learned++;
            }
        }
        // Scroll-only techniques have no node to ask for them, so they come from the same set the
        // ability gate checks (AbilityUnlocks#SCROLL_ONLY).
        for (ResourceLocation scrollOnly : AbilityUnlocks.scrollOnlyIds()) {
            if (data.getSkillData().learnScroll(scrollOnly)) {
                learned++;
            }
        }
        return learned;
    }

    /** The full price of the tree, so {@code points all} is enough even from an empty account. */
    private static int totalTreeCost() {
        int total = 0;
        for (Skill skill : Skill.all()) {
            total += skill.cost();
        }
        return total;
    }

    private static int claimBossMilestone(CommandContext<CommandSourceStack> ctx)
            throws CommandSyntaxException {
        String milestone = StringArgumentType.getString(ctx, "milestone");
        if (!ProgressionRules.KNOWN_BOSS_MILESTONES.contains(milestone)) {
            ctx.getSource().sendFailure(Component.translatable("commands.narutomod.debug.boss.unknown",
                    milestone));
            return 0;
        }
        ServerPlayer player = EntityArgument.getPlayer(ctx, "player");
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(data -> {
            data.claimBossMilestone(milestone);
        });
        ProgressionRules.tryGrantSixPaths(player);
        AddonDataSync.send(player);
        ctx.getSource().sendSuccess(() -> Component.translatable("commands.narutomod.debug.boss.claimed",
                milestone, player.getName().getString()), true);
        return Command.SINGLE_SUCCESS;
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> presetNameArgument() {
        return Commands.argument("name", StringArgumentType.word())
                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(PresetStore.names(), builder));
    }

    private static int savePreset(CommandContext<CommandSourceStack> ctx, String requestedName)
            throws CommandSyntaxException {
        String name = validPresetName(ctx, requestedName);
        if (name == null) {
            return 0;
        }
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        try {
            PresetStore.SaveResult result = PresetStore.save(player, name);
            ctx.getSource().sendSuccess(() -> Component.translatable(
                    "commands.narutomod.debug.preset.saved", name,
                    result.nodes(), result.scrolls(), result.points()), true);
            return Command.SINGLE_SUCCESS;
        } catch (IOException exception) {
            return presetFailure(ctx, name, exception);
        }
    }

    private static int updatePreset(CommandContext<CommandSourceStack> ctx, String requestedName)
            throws CommandSyntaxException {
        String name = validPresetName(ctx, requestedName);
        if (name == null) {
            return 0;
        }
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        if (!PresetStore.exists(name)) {
            return missingPreset(ctx, name);
        }
        try {
            PresetStore.SaveResult result = PresetStore.save(player, name);
            ctx.getSource().sendSuccess(() -> Component.translatable(
                    "commands.narutomod.debug.preset.updated", name,
                    result.nodes(), result.scrolls(), result.points()), true);
            return Command.SINGLE_SUCCESS;
        } catch (IOException exception) {
            return presetFailure(ctx, name, exception);
        }
    }

    private static int loadPreset(CommandContext<CommandSourceStack> ctx, String requestedName)
            throws CommandSyntaxException {
        String name = validPresetName(ctx, requestedName);
        if (name == null) {
            return 0;
        }
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        if (!PresetStore.exists(name)) {
            return missingPreset(ctx, name);
        }
        try {
            PresetStore.ApplyResult result = PresetStore.apply(player, name);
            ctx.getSource().sendSuccess(() -> Component.translatable(
                    "commands.narutomod.debug.preset.loaded", name,
                    result.nodes(), result.scrolls(), result.points()), true);
            return Command.SINGLE_SUCCESS;
        } catch (IOException exception) {
            return presetFailure(ctx, name, exception);
        }
    }

    private static int deletePreset(CommandContext<CommandSourceStack> ctx, String requestedName)
            throws CommandSyntaxException {
        String name = validPresetName(ctx, requestedName);
        if (name == null) {
            return 0;
        }
        // Keep every mutation player-only, even though deleting a global file does not use the body.
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        try {
            if (!PresetStore.delete(name)) {
                return missingPreset(ctx, name);
            }
            ctx.getSource().sendSuccess(() -> Component.translatable(
                    "commands.narutomod.debug.preset.deleted", name), true);
            return Command.SINGLE_SUCCESS;
        } catch (IOException exception) {
            return presetFailure(ctx, name, exception);
        }
    }

    private static int listPresets(CommandContext<CommandSourceStack> ctx) {
        List<String> names = PresetStore.names();
        if (names.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.translatable(
                    "commands.narutomod.debug.preset.list.empty"), false);
            return Command.SINGLE_SUCCESS;
        }

        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("commands.narutomod.debug.preset.list.header", names.size()));
        for (String name : names) {
            try {
                CompoundTag tag = PresetStore.read(name);
                lines.add(Component.translatable("commands.narutomod.debug.preset.list.entry", name,
                        tag.getList("skills", Tag.TAG_STRING).size(),
                        tag.getList("scrolls", Tag.TAG_STRING).size(), tag.getInt("points")));
            } catch (IOException exception) {
                return presetFailure(ctx, name, exception);
            }
        }
        for (Component line : lines) {
            ctx.getSource().sendSuccess(() -> line, false);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static String validPresetName(CommandContext<CommandSourceStack> ctx, String name) {
        if (PresetStore.isValidName(name)) {
            return name;
        }
        ctx.getSource().sendFailure(Component.translatable(
                "commands.narutomod.debug.preset.invalid", name));
        return null;
    }

    private static int missingPreset(CommandContext<CommandSourceStack> ctx, String name) {
        ctx.getSource().sendFailure(Component.translatable(
                "commands.narutomod.debug.preset.missing", name));
        return 0;
    }

    private static int presetFailure(CommandContext<CommandSourceStack> ctx, String name,
                                     IOException exception) {
        LOGGER.error("Failed to access preset {}", name, exception);
        ctx.getSource().sendFailure(Component.translatable(
                "commands.narutomod.debug.preset.failed", name));
        return 0;
    }

    private static INinjaData data(CommandContext<CommandSourceStack> ctx)
            throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        return player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .orElseThrow(() -> new IllegalStateException("Player is missing ninja data"));
    }
}
