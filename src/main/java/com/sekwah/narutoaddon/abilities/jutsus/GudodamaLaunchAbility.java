package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.entity.jutsuprojectile.ChakraOrbEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A Truth-Seeking Orb thrown as a bolt, or several of them at once.
 *
 * <p>The orbs are the mode's ammunition, so this is the plainest way to spend them: the black
 * spheres go out along the caster's look, stop at the first wall or body in the way, and come apart
 * there. Unlike a fireball they do not care what the ground is made of - they leave no crater and
 * no fire, they simply erase what they touch. Everything within four blocks of an impact takes the
 * same blow, allies excluded.</p>
 *
 * <p>A tap throws one orb. Holding the keys draws more orbs out of the halo, one every half second
 * up to the mode's whole stock, and letting go throws them all at once in a tight fan: each orb
 * lands its own blow, so a volley of N hits N times as hard as a single throw. The count on the
 * caster goes down by exactly the orbs that left the halo.</p>
 */
public class GudodamaLaunchAbility extends Ability implements Ability.Channeled, Ability.Cooldown {

    /** The black spheres are quiet until they land, and then the whole field knows. */
    @Override
    public int noiseRadius() {
        return 20;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "gudodama_launch");

    /** What one orb costs to pull out of the halo and throw. */
    private static final float COST = 40.0f;

    private static final int COOLDOWN = 20;
    private static final int CHAKRA_REGEN_DELAY = 20;

    /** How often another orb is drawn into the volley while the keys are held. */
    public static final int ORB_INTERVAL = 10;

    /** Orbs gathered so far, per caster, while the technique is held. */
    private static final Map<UUID, Integer> CHARGED = new HashMap<>();

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }

    /** A tap is a single-orb throw; it never fizzles for being too short. */
    @Override
    public boolean canActivateBelowMinCharge() {
        return true;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!NarutoConfig.rinneganEnabled && !NarutoConfig.tenseiganEnabled) {
            player.displayClientMessage(Component.translatable("jutsu.fail.six_paths.eye.disabled")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!SixPathsModeAbility.isActive(player)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.six_paths_mode.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }

        // 0 is the first tick of a held cast, -1 is a tap of a channeled technique. Both open the
        // volley and take the first orb out of the halo.
        boolean opening = chargeAmount <= 0;
        if (opening) {
            if (this.checkCooldown(player, ninjaData, this.getTranslationKey(ninjaData))) {
                return false;
            }
            if (SixPathsModeAbility.orbs(player) <= 0) {
                player.displayClientMessage(Component.translatable("jutsu.fail.gudodama.no_orbs",
                        Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                        .withStyle(ChatFormatting.RED), true);
                return false;
            }
        } else if (chargeAmount % ORB_INTERVAL == 0) {
            // The stock is what keeps the volley growing; with none left the hold simply stops
            // growing and the caster decides when to let go.
            if (SixPathsModeAbility.orbs(player) <= 0) {
                return true;
            }
        } else {
            // Nothing to draw on this tick.
            return true;
        }

        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, CHAKRA_REGEN_DELAY);
        if (opening) {
            SixPathsModeAbility.spendOrb(player);
            CHARGED.put(player.getUUID(), 1);
            // The opening volley feeds the mode once (40 per orb, mid class); later ticks are not.
            ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "six_paths_mode"), 2.0f);
        }
        return true;
    }

    /**
     * The gathering: every half second one more orb is pulled out of the halo into the volley,
     * until the stock is empty or the volley holds the whole allowance.
     */
    @Override
    public void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);

        int gathered = CHARGED.getOrDefault(player.getUUID(), 1);
        if (ticksChanneled > 0 && ticksChanneled % ORB_INTERVAL == 0
                && gathered < SixPathsModeAbility.MAX_ORBS
                && SixPathsModeAbility.orbs(player) > 0) {
            SixPathsModeAbility.spendOrb(player);
            gathered++;
            CHARGED.put(player.getUUID(), gathered);
            level.playSound(null, player, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS,
                    0.5f, 0.8f + 0.1f * gathered);
        }
        drawGathering(level, player, gathered, ticksChanneled);
    }

    /** Where the volley forms: a little ahead of the eyes, growing with the orbs inside it. */
    private static Vec3 gatherCenter(Player player, int gathered) {
        Vec3 look = player.getLookAngle();
        double ahead = 0.7d + 0.08d * (gathered - 1);
        return player.getEyePosition().add(look.scale(ahead)).subtract(0.0d, 0.15d, 0.0d);
    }

    /** Black motes closing into the growing cluster of spheres. */
    private static void drawGathering(ServerLevel level, Player player, int gathered, int ticksChanneled) {
        Vec3 center = gatherCenter(player, gathered);
        double radius = 0.18d + 0.08d * (gathered - 1);
        double spin = ticksChanneled * 0.35d;
        int points = 8 + gathered * 4;

        for (int i = 0; i < points; i++) {
            double angle = Math.PI * 2.0d * i / points + spin;
            double r = radius * (0.7d + 0.3d * Math.sin(ticksChanneled * 0.2d + i));
            level.sendParticles(ParticleTypes.SQUID_INK,
                    center.x + Math.cos(angle) * r,
                    center.y + Math.sin(angle * 1.7d) * r * 0.6d,
                    center.z + Math.sin(angle) * r,
                    1, 0.0d, 0.0d, 0.0d, 0.0d);
        }
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, center.x, center.y, center.z,
                2 + gathered, radius * 0.5d, radius * 0.5d, radius * 0.5d, 0.01d);
    }

    /** Letting go throws whatever was gathered; a tap throws the single orb it took. */
    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        Integer charged = CHARGED.remove(player.getUUID());
        if (charged == null) {
            return;
        }
        this.fireVolley(player, ninjaData, level, Mth.clamp(charged, 1, SixPathsModeAbility.MAX_ORBS));
        this.registerCooldown(player, ninjaData, this.getTranslationKey(ninjaData));
    }

    /**
     * Throws every gathered orb on one tick, in a narrow fan so they spread just enough to read as
     * separate spheres without turning the throw into a shotgun. Each orb deals the technique's
     * full damage, so the volley's total grows with the number of orbs in it.
     */
    private void fireVolley(Player player, INinjaData ninjaData, ServerLevel level, int power) {
        float mastery = Mastery.level(ninjaData, this);
        float damage = (float) (50.0d + 200.0d * mastery * mastery);

        Vec3 look = player.getLookAngle();
        double spread = power <= 1 ? 0.0d : Math.toRadians(2.0d);
        for (int i = 0; i < power; i++) {
            double offset = (i - (power - 1) / 2.0d) * spread;
            ChakraOrbEntity orb = ChakraOrbEntity.launch(player, 1.8d, 0.45f, (byte) 0,
                    damage, 4.0f, 1, true, mastery, look.yRot((float) offset));
            level.addFreshEntity(orb);
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.WITHER_SHOOT, SoundSource.PLAYERS, 0.6f, 0.7f + 0.05f * power);
        this.emitNoise(player);
    }

    /** A held volley is credited per tick while it gathers, not again on the throw. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }
}
