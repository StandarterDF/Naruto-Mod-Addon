package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.jutsus.TenseiganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.skills.SkillTree;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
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
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TruthOrbEvents {

    /** Share of a body-delivered blow the halo lets through. */
    private static final float DAMAGE_THROUGH = 0.5f;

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
}
