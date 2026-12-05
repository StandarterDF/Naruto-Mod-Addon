package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.events.GenjutsuEvents;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.Targeting;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * Kotoamatsukami: the gentlest of the eye's illusions, and the one that lasts.
 *
 * <p>It does not stun, blind or hurt. It simply tells a creature that the person in front of it is
 * on its own side, and a mind told that once does not go looking for a reason to disagree: the
 * creature drops whatever it was fighting and - for ten minutes at first, up to fifteen with
 * mastery - refuses to take the caster for an enemy again. The illusion is broken the moment the
 * caster strikes it, which is the whole shape of the technique: it buys a way past a guard rather
 * than a way through one, and the first blow has to be worth the ten minutes it ends.</p>
 *
 * <p>A mind that is too strong cannot be told something it does not already believe, so creatures
 * above two hundred and fifty health at first, or three hundred and seventy-five at full mastery,
 * are refused outright - whatever the creature is, with no exceptions for named bosses. The mark
 * itself is a timestamp and the caster's UUID in the creature's persistent data: the belief has to
 * survive the creature walking out of the loaded chunks and back, and no reference to a player
 * object should be held for that.
 * {@code SharinganIllusionEvents} is what reads it on every target change.</p>
 */
public class KotoamatsukamiAbility extends Ability implements Ability.Cooldown {

    /** The illusion is planted quietly, face to face, and travels no further than the look. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    public static final ResourceLocation ID = new ResourceLocation(NarutoAddonMod.MOD_ID, "kotoamatsukami");

    /** Game time until which the creature believes the named caster is an ally. */
    public static final String UNTIL_TAG = "narutomod:koto_until";

    /** UUID of the caster the creature was made to trust. */
    public static final String SOURCE_TAG = "narutomod:koto_source";

    /** Health ceiling at zero mastery, growing to three hundred and seventy-five when mastered. */
    private static final float MAX_TARGET_HEALTH = 250.0f;

    /** How far down the look ray the suggestion can be planted. Walls stop it, as they stop every eye. */
    private static final double RANGE = 10.0d;

    /** What it costs and how long before the eye can plant another belief. */
    private static final float COST = 120.0f;
    private static final int COOLDOWN = 20 * 60 * 10;

    /** Ten minutes at zero mastery, growing to fifteen minutes at full mastery. */
    private static final int DURATION = 20 * 60 * 10;

    @Override
    public ActivationType activationType() {
        return ActivationType.INSTANT;
    }


    /**
     * Ten minutes (12000 ticks). Mastery does not shorten it, so the wait is the same at every
     * mastery level; only the skill tree's cooldown nodes take anything off, applied after this
     * flat curve.
     */
    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    @Override
    public void registerCooldown(Player player, INinjaData ninjaData, String translationKey) {
        int cooldown = Mastery.applySkillCooldown(ninjaData, COOLDOWN);
        if (cooldown <= 0) {
            return;
        }
        ninjaData.getCooldownEvents().put(translationKey,
                new com.sekwah.narutoaddon.capabilities.CooldownTickEvent(cooldown));
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (!NarutoConfig.sharinganEnabled) {
            player.displayClientMessage(Component.translatable("jutsu.fail.sharingan.disabled")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!SharinganAbility.isActive(ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.sharingan.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!(Targeting.softTarget(player, RANGE, e -> e instanceof Mob) instanceof Mob target) || !isValidTarget(player, target)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.kotoamatsukami.notarget",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // Checked before the chakra is taken: a player looking at a boss should lose nothing for
        // the attempt, and finding out afterwards that it was never possible is the worse surprise.
        if (isTooStrong(ninjaData, target)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.kotoamatsukami.boss",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }

        float cost = this.masteryCost(ninjaData, COST);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, 20);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (!(Targeting.softTarget(player, RANGE, e -> e instanceof Mob) instanceof Mob target)) {
            return;
        }
        // The look was paid for a moment ago; the body can have died or been swapped since.
        if (!isValidTarget(player, target) || isTooStrong(ninjaData, target)) {
            return;
        }

        int duration = Mastery.scaledTicks(ninjaData, this, DURATION);

        // The mark is written before the target is dropped: a goal that puts the caster back into
        // the creature's sights later in the same tick then meets the mark and is refused, instead
        // of slipping through the gap between the two lines.
        target.getPersistentData().putLong(UNTIL_TAG, level.getGameTime() + duration);
        target.getPersistentData().putString(SOURCE_TAG, player.getStringUUID());
        // The creature does not forget what it was doing, it is persuaded that the caster is not
        // worth doing it to. Clearing the target is what makes that visible at once; the mark is
        // what keeps it true when the next thing tries to become a target.
        target.setTarget(null);

        // Delegate to the shared genjutsu machinery: it clears the piglin brain, points the mob at
        // the caster's enemies, and draws the WITCH particles that mark a mind being worked on.
        GenjutsuEvents.apply(player, target, duration);

        // Enchantment glyphs are the vanilla language for a mind being worked on, and the chime is
        // the one sound in the mod's register that reads as a thought arriving rather than a blow.
        level.sendParticles(ParticleTypes.ENCHANT, target.getX(),
                target.getY() + target.getBbHeight() * 0.8d, target.getZ(),
                30, 0.35d, 0.3d, 0.35d, 0.4d);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0f, 1.2f);
    }

    /** A belief needs a mind that chooses targets, and is never planted in an ally or a friend. */
    private boolean isValidTarget(Player caster, LivingEntity target) {
        if (target == caster || !target.isAlive() || target.isSpectator()) {
            return false;
        }
        return !target.isAlliedTo(caster) && !Friends.areFriends(caster, target);
    }

    /**
     * One line, no exceptions: a mind is too set in its ways above its mastery-scaled health limit,
     * whatever the creature happens to be.
     */
    private boolean isTooStrong(INinjaData ninjaData, LivingEntity target) {
        float maxHealth = Mastery.scaled(ninjaData, this, MAX_TARGET_HEALTH, 375.0f);
        return target.getHealth() > maxHealth;
    }
}
