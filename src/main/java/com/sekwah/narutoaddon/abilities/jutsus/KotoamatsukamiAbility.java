package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.events.GenjutsuEvents;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.MobArts;
import com.sekwah.narutoaddon.util.Targeting;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;

/**
 * Kotoamatsukami: the gentlest of the eye's illusions, and the one that lasts.
 *
 * <p>It does not stun, blind or hurt. It simply tells a creature that the person in front of it is
 * on its own side, and a mind told that once does not go looking for a reason to disagree: the
 * creature drops whatever it was fighting and - for thirty minutes at first, up to forty-five with
 * mastery - refuses to take the caster for an enemy again. While the belief lasts it also fights
 * the caster's enemies and follows when it falls too far behind. The illusion is broken the moment
 * the caster strikes it, which is the whole shape of the technique: it buys a way past a guard
 * rather than a way through one, and the first blow has to be worth the thirty minutes it ends.</p>
 *
 * <p>An ordinary mind that is too strong cannot be told something it does not already believe:
 * creatures with more than fifty times the caster's own maximum health - five thousand percent -
 * are refused. Among bosses only the mod's cartographer bounties of tiers 1 to 4 can be bent;
 * vanilla and Forge bosses (Wither, Ender Dragon, Warden, Elder Guardian, any {@code forge:bosses}
 * body), tier 5 bounties and other large boss bodies refuse the eye outright. The mark itself is a
 * timestamp and the caster's UUID in the creature's persistent data: the belief has to survive the
 * creature walking out of the loaded chunks and back, and no reference to a player object should
 * be held for that. {@code SharinganIllusionEvents} is what reads it on every target change.</p>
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

    /** How many times the caster's own maximum health a controllable mind may have: 5000%. */
    private static final float TARGET_HEALTH_RATIO = 50.0f;

    /** Forge's boss tag, so modpack bosses are refused as well as the vanilla ones. */
    private static final TagKey<EntityType<?>> FORGE_BOSSES = TagKey.create(Registries.ENTITY_TYPE,
            new ResourceLocation("forge", "bosses"));

    /** How far down the look ray the suggestion can be planted. Walls stop it, as they stop every eye. */
    private static final double RANGE = 10.0d;

    /** What it costs and how long before the eye can plant another belief. */
    private static final float COST = 120.0f;
    private static final int COOLDOWN = 20 * 60 * 10;

    /** Thirty minutes at zero mastery, growing to forty-five minutes at full mastery. */
    private static final int DURATION = 20 * 60 * 30;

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
        // Only the mod's cartographer bounties of tiers 1-4 are a boss this eye can bend; vanilla
        // and Forge bosses, tier 5 bounties and other boss bodies refuse it. Ordinary minds keep
        // the fiftyfold limit.
        if (isRefusedTarget(player, target)) {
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
        // The eye tells a mind a lifetime: full share to Sharingan (120, large class).
        ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "sharingan"), 5.0f);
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
        if (!isValidTarget(player, target) || isRefusedTarget(player, target)) {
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
        // Kotoamatsukami is a separate art and replaces the remaining hold of the same caster,
        // so the over-the-head countdown moves to the new duration even if a plain genjutsu is
        // already active on this victim. Only the mod's tier 1-4 bounty bosses get the
        // irresistible path; ordinary mobs keep the ordinary checks.
        if (isAllowedModBoss(target)) {
            GenjutsuEvents.applyIrresistible(player, target, duration, false, true);
        } else {
            GenjutsuEvents.apply(player, target, duration, false, true);
        }
        // A mind persuaded of your friendship stays yours: tame unowned animals the same way a
        // plain genjutsu does, so the bond outlasts the illusion.
        GenjutsuJutsuAbility.tryTame(player, target);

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
        return !Friends.isOwnSide(caster, target);
    }

    /**
     * One line for ordinary bodies: a mind with more than {@link #TARGET_HEALTH_RATIO} times the
     * caster's own maximum health is too set in its ways to be told anything. Mod bounty bosses
     * of tiers 1-4 are exempt and do not reach this check.
     */
    private boolean isTooStrong(Player caster, LivingEntity target) {
        float maxHealth = caster.getMaxHealth() * TARGET_HEALTH_RATIO;
        return target.getMaxHealth() > maxHealth;
    }

    /** @return whether Kotoamatsukami must refuse this target before spending chakra. */
    private boolean isRefusedTarget(Player caster, LivingEntity target) {
        if (isAllowedModBoss(target)) {
            return false;
        }
        if (isBossTarget(target)) {
            return true;
        }
        return isTooStrong(caster, target);
    }

    /** @return whether the target is one of the mod's cartographer bounty bosses, tiers 1 to 4. */
    private static boolean isAllowedModBoss(LivingEntity target) {
        if (!(target instanceof Mob mob) || !MobArts.isContractTarget(mob)) {
            return false;
        }
        int tier = mob.getPersistentData().getInt(MobArts.TAG_CONTRACT_TIER);
        return tier >= 1 && tier <= 4;
    }

    /**
     * @return whether the creature is a boss Kotoamatsukami refuses: vanilla/Forge bosses, any
     *         cartographer bounty outside tiers 1-4, or another large boss body
     */
    private static boolean isBossTarget(LivingEntity target) {
        if (target.getType().is(FORGE_BOSSES)
                || target instanceof WitherBoss
                || target instanceof EnderDragon
                || target instanceof Warden
                || target instanceof ElderGuardian) {
            return true;
        }
        if (!(target instanceof Mob mob)) {
            return false;
        }
        if (MobArts.isContractTarget(mob)) {
            return true;
        }
        return MobArts.isBossBody(mob);
    }
}
