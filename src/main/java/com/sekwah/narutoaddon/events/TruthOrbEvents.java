package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.jutsus.OtsutsukiWillAbility;
import com.sekwah.narutoaddon.abilities.jutsus.TenseiganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.skills.SkillTree;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * "Spheres of Truth" passive (Tenseigan branch): the halo itself turns blows aside.
 *
 * <p>Canon Tenseigan Chakra Mode uses its Truth-Seeking Balls offensively and defensively, so the
 * orbs no longer guard only the caster's back: any blow that comes from a body is softened while the
 * eye is open and the node is bought. The orbs themselves are drawn by
 * {@code TenseiganOrbRenderer} - it uses the same two conditions, which is what keeps the picture
 * and the effect from ever disagreeing.</p>
 *
 * <p>The Otsutsuki will carries the heavier half of the same idea. Because its halo regrows an orb
 * every 2.5-3.75 seconds (the Six Paths stock takes 3-10), the will can afford to spend one on a
 * single heavy blow: while the will is worn, a hit worth at least a quarter of the caster's maximum
 * health is taken on one orb from the ring behind the back, and the orb swallows half of it. One orb
 * per ten ticks at most, so a volley cannot strip the halo in a second.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TruthOrbEvents {

    /** Share of a body-delivered blow the halo lets through. */
    private static final float DAMAGE_THROUGH = 0.5f;

    /** A blow must take at least this share of the caster's maximum health to wake the will's orbs. */
    private static final float WILL_GUARD_SHARE = 0.25f;

    /** Share of such a blow one orb of the will's halo swallows. */
    private static final float WILL_GUARD_THROUGH = 0.5f;

    /** Ticks before another orb can take a blow; a volley must not empty the halo in a second. */
    private static final int WILL_GUARD_COOLDOWN = 10;

    /** Game time of the last orb spent by the will's guard. */
    private static final String WILL_GUARD_TICK_TAG = "narutomod:orb_will_guard_tick";

    private TruthOrbEvents() {
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof Player target)) {
            return;
        }
        if (target.level().isClientSide()) {
            return;
        }
        Entity attacker = event.getSource().getEntity();
        if (attacker == null) {
            attacker = event.getSource().getDirectEntity();
        }
        if (attacker == null || attacker == target) {
            return;
        }
        INinjaData data = target.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data == null) {
            return;
        }
        if (!SkillTree.hasUnlock(data.getSkillData().getUnlocked(), "mechanic:truth_orbs")) {
            return;
        }
        if (!TenseiganAbility.isActive(data)) {
            return;
        }
        event.setAmount(event.getAmount() * DAMAGE_THROUGH);
        if (target.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.END_ROD, target.getX(), target.getY() + target.getBbHeight() * 0.5d,
                    target.getZ(), 6, 0.4d, 0.4d, 0.4d, 0.02d);
        }
    }

    /**
     * The will's guard: one orb from the halo behind the caster takes half of a heavy blow.
     *
     * <p>LOWEST on the damage event, so the amount read is the one that would really reach the
     * body - after armour, enchantments and the eye's and will's own factors - and a blow that
     * another handler already refused spends nothing. The orb is spent from the Tenseigan halo,
     * which is the fast stock; the Six Paths orbs stay the slow, deliberate supply.</p>
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onWillGuard(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof Player target) || target.level().isClientSide()) {
            return;
        }
        float amount = event.getAmount();
        if (amount <= 0.0f || amount < target.getMaxHealth() * WILL_GUARD_SHARE) {
            return;
        }
        INinjaData data = target.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (data == null) {
            return;
        }
        if (!OtsutsukiWillAbility.isActive(data) || !TenseiganAbility.isActive(data)) {
            return;
        }
        CompoundTag persistent = target.getPersistentData();
        long now = target.level().getGameTime();
        if (persistent.contains(WILL_GUARD_TICK_TAG)
                && now - persistent.getLong(WILL_GUARD_TICK_TAG) < WILL_GUARD_COOLDOWN) {
            return;
        }
        if (!TenseiganAbility.spendOrb(data)) {
            return;
        }
        persistent.putLong(WILL_GUARD_TICK_TAG, now);
        event.setAmount(amount * WILL_GUARD_THROUGH);
        if (target.level() instanceof ServerLevel level) {
            Vec3 back = target.position()
                    .add(0.0d, target.getBbHeight() * 0.6d, 0.0d)
                    .subtract(target.getLookAngle().normalize().scale(0.6d));
            level.sendParticles(ParticleTypes.END_ROD, back.x, back.y, back.z, 10, 0.25d, 0.25d, 0.25d, 0.03d);
        }
    }
}
