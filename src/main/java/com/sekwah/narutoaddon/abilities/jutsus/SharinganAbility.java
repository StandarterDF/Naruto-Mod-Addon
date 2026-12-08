package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.events.GenjutsuEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;

/**
 * The Sharingan: the copy wheel, worn as a stance.
 *
 * <p>It is the eye of reading a fight. While it is open the caster can weigh up whoever they are
 * looking at - their health, their armour and every effect on them are shown in the corner of the
 * screen - and an illusion cannot hide from it: a mob held in a genjutsu is lit up with chakra, and
 * the blindness an illusion leans on is shaken off the caster's own eyes every tick. What it does
 * not do is hand out capacity, which is the Rinnegan's trick; the Sharingan is cheap to hold and
 * the two eyes are not interchangeable.</p>
 *
 * <p>Its offensive half is {@link AmaterasuAbility}, which only works through an open eye.</p>
 */
public class SharinganAbility extends AbstractDojutsuAbility {

    /** The eye is pure perception, so opening it makes almost no noise. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "sharingan");

    /** Base chakra cost identifying the eye; live upkeep follows the shared mode curve. */
    private static final float CHAKRA_PER_TICK = 0.35f;

    /** How far the eye picks out a mob caught in an illusion, before and after full mastery. */
    private static final double ILLUSION_RANGE = 20.0d;
    private static final double ILLUSION_RANGE_MAX = 30.0d;

    @Override
    protected ResourceLocation eyeId() {
        return ID;
    }

    @Override
    protected boolean enabled() {
        return NarutoConfig.sharinganEnabled;
    }

    @Override
    protected String disabledKey() {
        return "jutsu.fail.sharingan.disabled";
    }

    @Override
    protected float chakraPerTick() {
        return CHAKRA_PER_TICK;
    }

    /** @return the eye's base per-tick price; live upkeep comes from the shared mode curve. */
    public static float chakraPerTick(INinjaData ninjaData) {
        return CHAKRA_PER_TICK;
    }

    /** @return how far the eye detects illusions at the caster's current mastery. */
    public static double illusionRange(INinjaData ninjaData) {
        return Mastery.scaled(ninjaData, ID,
                (float) ILLUSION_RANGE, (float) ILLUSION_RANGE_MAX);
    }

    /** @return how far an illusion pulls a mob's attention at the caster's current mastery. */
    public static double illusoryTauntRange(INinjaData ninjaData) {
        return Mastery.scaled(ninjaData, ID, 16.0f, 24.0f);
    }

    @Override
    protected void aura(ServerLevel level, Player player, INinjaData ninjaData) {
        // The red chakra of the eye itself: sparse, so it reads as an eye and not as a torch.
        if (player.tickCount % 5 == 0) {
            level.sendParticles(ParticleTypes.CRIT, player.getX(),
                    player.getY() + player.getBbHeight() * 0.9d, player.getZ(),
                    2, 0.18d, 0.08d, 0.18d, 0.01d);
        }

        // An illusion is visible to this eye: every mob the caster can see that is held in one is
        // marked with a slow drift of chakra, so the caster knows which of the bodies in front of
        // them is fighting something that is not there.
        if (player.tickCount % 10 == 0) {
            for (Mob mob : level.getEntitiesOfClass(Mob.class,
                    player.getBoundingBox().inflate(illusionRange(ninjaData)))) {
                if (!GenjutsuEvents.isUnderGenjutsu(mob) || !player.hasLineOfSight(mob)) {
                    continue;
                }
                level.sendParticles(ParticleTypes.ENCHANT, mob.getX(),
                        mob.getY() + mob.getBbHeight() + 0.25d, mob.getZ(),
                        4, 0.25d, 0.15d, 0.25d, 0.02d);
            }
        }

        // The eye sees through the blind an illusion puts on the mind. Nothing in the mod can put a
        // player under genjutsu today, but the counter is part of what the eye is, and it costs one
        // effect lookup to keep it honest.
        if (player.hasEffect(MobEffects.DARKNESS)) {
            player.removeEffect(MobEffects.DARKNESS);
        }
    }

    /** @return whether the caster has the Sharingan open right now. */
    public static boolean isActive(INinjaData ninjaData) {
        return isEyeActive(ninjaData, ID);
    }

    /**
     * Chance to read an incoming projectile and let it pass: 7.5% with the eye freshly opened, 20%
     * at full mastery. The eye has to be open; it is a trick of the eye, not free evasion.
     */
    public static float projectileDodgeChance(INinjaData ninjaData) {
        return Mastery.scaled(ninjaData, ID, 0.075f, 0.20f);
    }

    /**
     * Chance that one of the caster's own arrows is corrected toward whatever the crosshair is on:
     * 10% at first, 35% when the eye is lived in. The correction still respects walls.
     */
    public static float arrowGuidanceChance(INinjaData ninjaData) {
        return Mastery.scaled(ninjaData, ID, 0.10f, 0.35f);
    }

    /**
     * One projectile against one player: a deterministic roll from the two UUIDs.
     *
     * <p>{@code Projectile#canHitEntity} runs on both sides, and a plain {@code Random} would give
     * the client and the server different answers - the arrow would visibly bounce off while the
     * server had already decided it missed. Seeding a throwaway generator from the IDs keeps the
     * prediction honest and costs nothing per tick.</p>
     */
    public static boolean dodgesProjectile(Player player, INinjaData ninjaData, Projectile projectile) {
        if (player == null || ninjaData == null || projectile == null) {
            return false;
        }
        if (!NarutoConfig.sharinganEnabled || !isActive(ninjaData)) {
            return false;
        }
        float chance = projectileDodgeChance(ninjaData);
        if (chance <= 0.0f) {
            return false;
        }
        RandomSource random = RandomSource.create(
                projectile.getUUID().getMostSignificantBits()
                        ^ projectile.getUUID().getLeastSignificantBits()
                        ^ player.getUUID().getMostSignificantBits()
                        ^ ((long) player.getId() << 17));
        return random.nextFloat() < chance;
    }

    /**
     * A burnt-out eye does not open. Izanagi writes a lock timestamp in the caster's persistent
     * data when it spends the eye; until that runs out the stance cannot be started, and the caster
     * is told how long is left instead of wondering why the key does nothing.
     */
    @Override
    public boolean canStartToggle(Player player, INinjaData ninjaData) {
        long until = player.getPersistentData().getLong(IzanagiAbility.SHARINGAN_LOCK_UNTIL_TAG);
        long now = player.level().getGameTime();
        if (until > now) {
            long seconds = Math.max(1L, (until - now + 19L) / 20L);
            player.displayClientMessage(Component.translatable("jutsu.fail.izanagi.burned",
                    Component.literal(String.valueOf(seconds)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (until > 0L) {
            player.getPersistentData().remove(IzanagiAbility.SHARINGAN_LOCK_UNTIL_TAG);
        }
        return super.canStartToggle(player, ninjaData);
    }

    /**
     * The rewritten moment belongs to the eye that rewrote it: closing the Sharingan lets the death
     * happen. Without this a caster could prepare Izanagi, close the eye and carry the mark for the
     * whole session, which is a free second life rather than a technique.
     */
    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        super.handleAbilityEnded(player, ninjaData, ticksActive);
        player.getPersistentData().remove(IzanagiAbility.ARMED_TAG);
    }
}
