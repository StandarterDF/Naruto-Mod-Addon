package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeFlight;
import com.sekwah.narutoaddon.abilities.ModeResourceCurve;
import com.sekwah.narutoaddon.abilities.jutsus.SharinganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Obito's half-in-the-other-world trick, on its own key: while the stance is up the caster's body is
 * smoke, passing through walls and through anything that swings at them.
 *
 * <p>This used to be welded onto {@link KamuiJutsuAbility}, which made the eye do two unrelated
 * things at once and left no way to walk through a wall without also risking a trip into the pocket.
 * It is its own toggle now. Turning it on costs chakra every tick, so it is a stance to hold through
 * a wall and not a way to live.</p>
 *
 * <p>Two things have to be true on <b>both</b> sides for a walk through a wall to work. Collisions
 * are dropped ({@code noPhysics}) so the client stops pushing the caster back out of the block the
 * server is letting them pass through, and gravity is dropped so they do not sink through the floor
 * on the way. Both are applied from {@link #apply}, which is driven every tick before the player
 * moves - it has to be, because vanilla resets {@code noPhysics} at the top of {@code Player#tick}.</p>
 *
 * <p>Gravity being off would otherwise leave the caster unable to go up or down, only sideways, so
 * while phasing they are also given flight. The flight state they had before is written onto the
 * player and put back when the body turns solid again, so a creative caster keeps their wings and a
 * survival one does not suddenly keep them either.</p>
 */
public class KamuiPhaseAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {
    /**
     * How far a cast of this technique carries as a game event. Silent: nothing here disturbs the world.
     */
    @Override
    public int noiseRadius() {
        return 0;
    }


    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "kamui_phasing");

    /** Key this stance uses in the shared flight ledger. */
    private static final String FLIGHT_KEY = "kamui_phase";

    /** Marks a body this stance has touched, so its collision/gravity is only restored here. */
    private static final String TOUCHED_TAG = "narutomod:kamuiPhaseTouched";

    /**
     * The old per-mode snapshot tag. Only read once, to hand back flight lent by builds that came
     * before {@link ModeFlight}; removed as soon as it is used.
     */
    private static final String LEGACY_FLIGHT_TAG = "narutomod:kamuiPhaseFlight";

    /** Flight speed the smoke body moves at. */
    private static final float PHASE_FLYING_SPEED = 0.04f;

    /** Game time the current continuous phase began, written by {@code KamuiEvents}. */
    public static final String START_TAG = "narutomod:kamuiPhaseStart";

    /** Game time until which the body must stay solid after phasing ends. */
    public static final String LOCKOUT_TAG = "narutomod:kamuiPhaseLockout";

    /** One second of materialisation before the caster may phase again. */
    public static final int LOCKOUT_TICKS = 20;

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    @Override
    public boolean canStartToggle(Player player, INinjaData ninjaData) {
        if (!SharinganAbility.isActive(ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.kamui.sharingan",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // A body that has just come back into the world has to be solid for a moment before it can
        // slip out again; checked before the price so an early recast never spends chakra.
        int wait = lockoutTicksLeft(player);
        if (wait > 0) {
            player.displayClientMessage(Component.translatable("jutsu.fail.cooldown",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW),
                    Component.literal(String.valueOf((wait + 19) / 20)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        if (!super.canStartToggle(player, ninjaData)) {
            return false;
        }
        // Switching the phasing stance on feeds the eye once. The stance has no discrete opening
        // price (its drain is the rising curve), so this is the small share.
        ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "sharingan"), 0.5f);
        return true;
    }

    /** @return the materialisation wait still running on this caster, in ticks, or zero. */
    public static int lockoutTicksLeft(Player player) {
        long until = player.getPersistentData().getLong(LOCKOUT_TAG);
        long now = player.level().getGameTime();
        return until <= now ? 0 : (int) Math.min(Integer.MAX_VALUE, until - now);
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!SharinganAbility.isActive(ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.kamui.sharingan",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // The rising curve replaces the old mastery-scaled flat price. The stance is still capped
        // by KamuiEvents at kamuiPhaseMaxSeconds (120 by default); mastery now slows the ramp
        // instead of making it cheap. The Sage discount is already inside the curve row
        // (ModeResourceCurve applies sageUpkeepMultiplier to both base and ramp), so multiplying
        // again here would charge 0.64x instead of the documented 0.8x.
        float cost = ModeResourceCurve.currentUpkeepPerTick(ID, ninjaData);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, 0);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        // Mastery is paid for the time the body stays smoke, not for switching the stance on.
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);
        // The body is being kept out of the way by KamuiEvents#onLivingHurt, so there is nothing to
        // look after here beyond the odd wisp so the caster can see the stance is up.
        if (player.level() instanceof ServerLevel level && player.tickCount % 4 == 0) {
            level.sendParticles(ParticleTypes.PORTAL, player.getX(),
                    player.getY() + player.getBbHeight() * 0.5d, player.getZ(),
                    3, 0.3d, 0.5d, 0.3d, 0.05d);
        }
    }

    /**
     * A stance is mastered by holding it, not by switching it on, so the credit is paid per active
     * tick from {@link #performServer} and this records nothing.
     */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // The toggle state is synced; the client only has to keep not colliding, see apply().
    }

    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        ninjaData.resetModeElapsed(ID);
        // Closing the stance ends this hold; the next opening starts at the cheap base of the curve.
        release(player, ninjaData);
        // Whether the caster let go or the time limit ran out, the body is solid again and has to
        // spend a moment in the world before it can phase out a second time.
        player.getPersistentData().remove(START_TAG);
        player.getPersistentData().putLong(LOCKOUT_TAG, player.level().getGameTime() + LOCKOUT_TICKS);
    }

    /** @return whether the caster's body is currently smoke. */
    public static boolean isActive(INinjaData ninjaData) {
        return ToggleState.isActive(ninjaData, ID);
    }

    /**
     * Applies, or takes away, the phasing body. Called every tick on both sides, before the player
     * moves.
     *
     * <p>It has to run that early: {@code Player#tick} starts with {@code noPhysics = isSpectator()},
     * so anything written after the player has moved is wiped again before the next step and the
     * caster walks into walls like anybody else. The flight half is server side only, since player
     * abilities are synced from there.</p>
     */
    public static void apply(Player player) {
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .ifPresent(ninjaData -> {
                    boolean phasing = isActive(ninjaData);
                    // A spectator walks through walls by vanilla rule, and that has to survive this
                    // hook: writing noPhysics = false under them put the spectator back into
                    // collision with the world, which is exactly what a spectator must never have.
                    boolean passThrough = phasing || player.isSpectator();
                    if (phasing && !player.isSprinting()) {
                        player.setSprinting(true);
                        player.getPersistentData().putBoolean(TOUCHED_TAG, true);
                    }
                    if (player.noPhysics != passThrough) {
                        player.noPhysics = passThrough;
                    }
                    if (phasing) {
                        player.setOnGround(false);
                    }
                    if (phasing) {
                        if (!player.isNoGravity()) {
                            player.setNoGravity(true);
                        }
                        player.getPersistentData().putBoolean(TOUCHED_TAG, true);
                    } else if (!player.isSpectator() && player.getPersistentData().getBoolean(TOUCHED_TAG)) {
                        // Spectators keep the vanilla floating state; only a caster this stance
                        // actually touched gets gravity back. The client-side mark is dropped once it
                        // has been honoured, so it cannot keep clearing another system's noGravity.
                        if (player.isNoGravity()) {
                            player.setNoGravity(false);
                        }
                        if (player.level().isClientSide) {
                            player.getPersistentData().remove(TOUCHED_TAG);
                        }
                    }
                    if (!player.level().isClientSide) {
                        applyFlight(player, phasing);
                    }
                });
    }

    /**
     * Takes the smoke body's wings from the shared flight ledger and hands them back when the body
     * turns solid.
     *
     * <p>This used to keep its own snapshot of {@code mayfly}/{@code flying}, which went stale the
     * moment another lending mode was opened or closed while the phase was up: closing the phase then
     * restored flight the caster never had, and the camera kept flying after the stance ended.
     * {@link ModeFlight} keeps one baseline for the whole body and only the last lender restores it.
     * It also has to be a pure read here - the ledger is written once per tick at most, because
     * {@code onUpdateAbilities} is a synced packet and the old code fired it on every tick when the
     * speed comparison used the wrong value.</p>
     */
    private static void applyFlight(Player player, boolean phasing) {
        if (phasing) {
            ModeFlight.lendFlying(player, FLIGHT_KEY, PHASE_FLYING_SPEED);
            return;
        }
        if (ModeFlight.isLent(player, FLIGHT_KEY)) {
            ModeFlight.withdraw(player, FLIGHT_KEY);
        }
        // Old saves kept their own snapshot in this tag; hand it back once so an upgrade cannot
        // leave flight behind either.
        dropLegacySnapshot(player);
    }

    /**
     * Hands back flight borrowed by a build that still wrote its own snapshot. Without this a caster
     * upgrading mid-session would keep the wings the old code lent and never took away.
     */
    private static void dropLegacySnapshot(Player player) {
        ModeFlight.dropLegacy(player, LEGACY_FLIGHT_TAG);
    }

    /**
     * Puts the caster down safely and gives them their body back, used both when the stance is
     * switched off and when death or a logout should have ended it.
     */
    public static void release(Player player, INinjaData ninjaData) {
        applyFlight(player, false);
        // A spectator is allowed to stand inside walls; restoring collisions there would be the bug,
        // not the fix.
        player.noPhysics = player.isSpectator();
        if (!player.isSpectator()) {
            player.setNoGravity(false);
        }
        // The stance forced the body to sprint so the smoke moved at speed; nothing else owns that
        // flag, so it has to be let go with the stance or the caster runs everywhere afterwards.
        if (player.getPersistentData().getBoolean(TOUCHED_TAG)) {
            player.getPersistentData().remove(TOUCHED_TAG);
            if (player.isSprinting()) {
                player.setSprinting(false);
            }
        }
        unstick(player);
    }

    /**
     * Puts a caster who switched the stance off while standing inside a wall back into open air, so
     * phasing is never a way to be buried alive.
     */
    public static void unstick(Player player) {
        Level level = player.level();
        if (level.noCollision(player, player.getBoundingBox())) {
            return;
        }
        BlockPos origin = player.blockPosition();
        for (int dy = 0; dy <= 4; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    BlockPos pos = origin.offset(dx, dy, dz);
                    Vec3 spot = Vec3.atBottomCenterOf(pos);
                    if (level.noCollision(player, player.getBoundingBox().move(spot.subtract(player.position())))) {
                        player.teleportTo(spot.x, spot.y, spot.z);
                        return;
                    }
                }
            }
        }
    }
}
