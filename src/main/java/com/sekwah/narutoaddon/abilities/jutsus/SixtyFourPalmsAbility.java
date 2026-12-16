package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.capabilities.enemychakra.EnemyChakra;
import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.util.Targeting;
import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class SixtyFourPalmsAbility extends Ability implements Ability.Channeled, Ability.Cooldown, Ability.HandleEnded {

    @Override
    public int noiseRadius() {
        return 10;
    }


    public static final ResourceLocation ID = new ResourceLocation("narutoaddon", "sixty_four_palms");

    private static final double RANGE = 3.0d;

    private static final float COST_PER_TICK = 0.25f;

    private static final int COOLDOWN = 240;

    private static final float PALM_DAMAGE = 1.5f;

    private static final float PALM_DRAIN = 4.0f;

    /** Palms the kata can reach at a given mastery of the technique: 2 at the start, 64 at the end. */
    private static final float[] PALM_MASTERY = {0.0f, 0.10f, 0.25f, 0.45f, 0.65f, 0.85f};

    private static final int[] PALM_COUNTS = {2, 4, 8, 16, 32, 64};

    private static final int[] PALM_TICKS = {20, 40, 60, 80, 100, 120};

    public static final List<PendingStrike> PENDING = new ArrayList<>();

    public record PendingStrike(UUID casterId, UUID targetId, ResourceKey<Level> dimension, long executeAt, int index, int total, float damage, float drain) {
    }

    @Override
    public ActivationType activationType() {
        return ActivationType.CHANNELED;
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    @Override
    public boolean canActivateBelowMinCharge() {
        return false;
    }

    @Override
    public boolean hideChannelMessages() {
        return true;
    }

    /** How many palms the caster has learned to close; the kata cannot reach past this. */
    private int maxPalms(INinjaData ninjaData) {
        if (!NarutoConfig.masteryEnabled) {
            return 64;
        }
        float level = this.masteryLevel(ninjaData);
        int palms = PALM_COUNTS[0];
        for (int i = 0; i < PALM_MASTERY.length; i++) {
            if (level >= PALM_MASTERY[i]) {
                palms = PALM_COUNTS[i];
            }
        }
        return palms;
    }

    /** The tick of the hold at which the learned number of palms is reached. */
    private int maxHoldTicks(INinjaData ninjaData) {
        int palms = this.maxPalms(ninjaData);
        for (int i = 0; i < PALM_COUNTS.length; i++) {
            if (PALM_COUNTS[i] == palms) {
                return PALM_TICKS[i];
            }
        }
        return PALM_TICKS[PALM_TICKS.length - 1];
    }

    @Override
    public boolean handleCost(Player player, INinjaData ninjaData, int chargeAmount) {
        if (chargeAmount < 0) {
            return false;
        }
        if (chargeAmount <= 0 && this.checkCooldown(player, ninjaData, this.getTranslationKey(ninjaData))) {
            return false;
        }
        if (chargeAmount == 0) {
            player.displayClientMessage(Component.translatable("jutsu.channel.start",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.GREEN), true);
        }
        if (!NarutoConfig.byakuganEnabled) {
            player.displayClientMessage(Component.translatable("jutsu.fail.byakugan.disabled")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!ByakuganAbility.isActive(ninjaData)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.byakugan.required",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (chargeAmount > this.maxHoldTicks(ninjaData)) {
            return false;
        }
        float cost = this.masteryCost(ninjaData, COST_PER_TICK);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, 20);
        // The opening tick of the volley feeds the eye once; the upkeep ticks that follow are not.
        if (chargeAmount == 0) {
            ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "byakugan"), 0.5f);
        }
        return true;
    }

    @Override
    public void handleChannelling(Player player, INinjaData ninjaData, int ticksChanneled) {
        this.recordMasteryCredit(player, ninjaData, Ability.MASTERY_CREDIT_PER_TICK);
        int palms = palmsAt(ticksChanneled);
        if (palms > 0) {
            player.displayClientMessage(Component.translatable("jutsu.sixty_four_palms.charge", palms)
                    .withStyle(ChatFormatting.AQUA), true);
        }
    }

    /** The number of palms reached exactly at this tick of the hold, or zero between milestones. */
    private static int palmsAt(int ticks) {
        switch (ticks) {
            case 20:
                return 2;
            case 40:
                return 4;
            case 60:
                return 8;
            case 80:
                return 16;
            case 100:
                return 32;
            case 120:
                return 64;
            default:
                return 0;
        }
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        int hits = Math.min(hitsForTicks(ticksActive), this.maxPalms(ninjaData));
        if (hits <= 0) {
            return;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        // The hold is allowed to be performed at nothing: the body is chosen at the moment the
        // kata is released, so the caster can charge first and pick the mark afterwards.
        Entity looked = Targeting.softTarget(player, RANGE, e -> e instanceof LivingEntity);
        if (!(looked instanceof LivingEntity target) || !canStrike(player, target)) {
            player.displayClientMessage(Component.translatable("jutsu.fail.sixty_four_palms.notarget",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        long now = level.getGameTime();
        // The palm's weight is read once, at the moment the kata is released: the strikes that follow
        // are already in flight and must not change value if the caster's mastery moves meanwhile.
        float palm = ByakuganAbility.masteredDamage(ninjaData, this, PALM_DAMAGE);
        float drain = Mastery.scaledBonus(ninjaData, this, PALM_DRAIN);
        for (int i = 0; i < hits; i++) {
            PENDING.add(new PendingStrike(player.getUUID(), target.getUUID(), level.dimension(), now + i, i, hits, palm, drain));
        }
        this.registerCooldown(player, ninjaData, this.getTranslationKey(ninjaData));
    }

    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    private static int hitsForTicks(int ticks) {
        if (ticks >= 120) {
            return 64;
        }
        if (ticks >= 100) {
            return 32;
        }
        if (ticks >= 80) {
            return 16;
        }
        if (ticks >= 60) {
            return 8;
        }
        if (ticks >= 40) {
            return 4;
        }
        if (ticks >= 20) {
            return 2;
        }
        return 0;
    }

    private static boolean canStrike(Player caster, LivingEntity target) {
        if (target == caster || target.isRemoved() || target.isSpectator() || !target.isAlive()) {
            return false;
        }
        if (target instanceof Player other && (other.isCreative() || other.isSpectator())) {
            return false;
        }
        return !target.isAlliedTo(caster) && !Friends.areFriends(caster, target);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = event.getServer();
        Iterator<PendingStrike> it = PENDING.iterator();
        while (it.hasNext()) {
            PendingStrike ps = it.next();
            ServerLevel level = server.getLevel(ps.dimension());
            if (level == null) {
                it.remove();
                continue;
            }
            if (level.getGameTime() < ps.executeAt()) {
                continue;
            }
            it.remove();
            Player caster = server.getPlayerList().getPlayer(ps.casterId());
            // A dead or gone caster takes the rest of the kata with them.
            if (caster == null || !caster.isAlive() || caster.level().dimension() != ps.dimension()) {
                continue;
            }
            Entity targetEntity = level.getEntity(ps.targetId());
            if (!(targetEntity instanceof LivingEntity target) || !target.isAlive()) {
                continue;
            }
            target.invulnerableTime = 0;
            float damage = ps.damage() + target.getArmorValue() * 0.15f;
            com.sekwah.narutoaddon.util.TechniqueDamage.hurtAs(target,
                    caster != null ? caster.damageSources().playerAttack(caster) : level.damageSources().magic(),
                    com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(caster, damage), "sixty_four_palms");
            // Only a caster who has learned the Byakugan's reading of the inner pool reaches it.
            if (caster != null) {
                INinjaData casterData = caster.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                        .resolve().orElse(null);
                if (EnemyChakra.canReach(casterData)) {
                    EnemyChakra.drain(target, ps.drain());
                }
            }
            level.sendParticles(ParticleTypes.CRIT, target.getX(),
                    target.getY() + target.getBbHeight() * 0.5d, target.getZ(),
                    3, 0.1d, 0.1d, 0.1d, 0.05d);
            if (ps.index() == ps.total() - 1) {
                Vec3 dir = caster != null ? caster.getLookAngle() : new Vec3(0.0d, 0.0d, 1.0d);
                target.setDeltaMovement(dir.x * 1.2d, 0.4d, dir.z * 1.2d);
                target.hurtMarked = true;
            }
        }
    }

    /** Nothing is held between casts any more: the mark is taken at release, so a broken hold leaves no state. */
    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
    }

    @SubscribeEvent
    public static void onServerStopping(net.minecraftforge.event.server.ServerStoppingEvent event) {
        PENDING.clear();
    }
}
