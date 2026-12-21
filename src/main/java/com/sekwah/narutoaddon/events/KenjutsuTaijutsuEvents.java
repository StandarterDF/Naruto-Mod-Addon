package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.AbilityUnlocks;
import com.sekwah.narutoaddon.abilities.NarutoAbilities;
import com.sekwah.narutoaddon.abilities.JutsuEffects;
import com.sekwah.narutoaddon.abilities.jutsus.CamelliaDanceAbility;
import com.sekwah.narutoaddon.abilities.jutsus.PalmBlockAbility;
import com.sekwah.narutoaddon.abilities.jutsus.ParryAbility;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.entity.ai.CloneCombatAI;
import com.sekwah.narutoaddon.entity.ai.WorkerTrace;
import com.sekwah.narutoaddon.item.ComboSwordItem;
import com.sekwah.narutoaddon.item.weapons.BoneBladeItem;
import com.sekwah.narutoaddon.registries.NarutoRegistries;
import com.sekwah.narutoaddon.util.CloneModes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * What the kenjutsu and taijutsu stances do that an ability cannot do for itself.
 *
 * <p>A technique knows how to start, how to stop and what it costs; it does not know that a blow is
 * about to land on the caster, and it cannot see the arrow already in the air. The two guards in this
 * pack are therefore split in half: the abilities hold the stance and write the mark, and the rolls,
 * the stamina spent per parry and the answer to the attacker are made here, from the mark, on the
 * server.</p>
 *
 * <p>The same is true of the two timed consequences this block leaves behind. A bleeding wound is a
 * mark on the victim rather than a task owned by the blade that made it, and a creature whose mind
 * was knocked out by an inner strike has to be given it back when the count runs out. Both are
 * enforced here so that they survive the caster walking away, logging out or dying.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class KenjutsuTaijutsuEvents {

    /**
     * Remembers the body a sword actually cut, so the vacuum blade draws of the same swing does not
     * bill it again. Recorded from {@link net.minecraftforge.event.entity.player.AttackEntityEvent}
     * rather than from the hurt event: the crescent's own blow also arrives as a player attack, and
     * would otherwise mark itself.
     */
    @SubscribeEvent
    public static void onAttackEntity(net.minecraftforge.event.entity.player.AttackEntityEvent event) {
        Player player = event.getEntity();
        if (player.level().isClientSide
                || !(player.getMainHandItem().getItem() instanceof net.minecraft.world.item.SwordItem)
                || !(event.getTarget() instanceof LivingEntity target)) {
            return;
        }
        player.getPersistentData().putInt(com.sekwah.narutoaddon.abilities.jutsus.VacuumBladeAbility.HAND_TARGET,
                target.getId());
        player.getPersistentData().putLong(com.sekwah.narutoaddon.abilities.jutsus.VacuumBladeAbility.HAND_AT,
                player.level().getGameTime());
    }

    /** What an open wound costs its bearer, and how often. */
    private static final float BLEED_DAMAGE = 1.0f;
    private static final int BLEED_INTERVAL = 40;

    /**
     * Fraction of a blocked blow that still gets through: the rest is turned aside by the guard.
     * Public so the Hiramekarei can work out how much it absorbed without a second copy of the number.
     */
    public static final float GUARD_DAMAGE_LEFT = 0.35f;

    private KenjutsuTaijutsuEvents() {
    }

    /**
     * A blow that is about to land on a guarded caster: the blade or the palms may turn it aside, and
     * either answer costs stamina and comes back at the attacker.
     *
     * <p>Only blows with a body behind them are considered - an ordinary swing or something thrown -
     * because the guards are made of a hand and an edge, and neither meets falling damage, fire or a
     * potion. A parried projectile is knocked out of the air and nothing more: there is no arm on the
     * other end of an arrow to cut back.</p>
     */
    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || !victim.isAlive()) {
            return;
        }
        // A technique the caster's own hand threw is not something a guard can meet.
        if (event.getSource().getEntity() == victim) {
            return;
        }
        Entity direct = event.getSource().getDirectEntity();
        Entity sourceEntity = event.getSource().getEntity();
        LivingEntity attacker = sourceEntity instanceof LivingEntity living && living != victim
                ? living
                : null;
        boolean projectile = direct instanceof Projectile;
        if (attacker == null && !projectile) {
            return;
        }

        // The sword first, because it is the better guard when it is up; the two can never both be
        // up at once, since one needs a blade in the hand and the other needs the hands empty.
        // A raised blade is a deliberate move: it turns the next blow aside outright and is then
        // spent, so timing matters rather than luck.
        if (victim instanceof Player p && ParryAbility.isActive(p) && ParryAbility.hasSword(p)
                && payBlock(p, ParryAbility.ID, ParryAbility.BLOCK_STAMINA,
                ParryAbility.BLOCK_REGEN_DELAY)) {
            ParryAbility.consume(p);
            event.setCanceled(true);
            guardSparks(p, true);
            if (attacker != null && attacker.isAlive()) {
                // The counter is the caster's own cut, so it carries their name rather than nobody's.
                attacker.hurt(p.damageSources().thrown(p, p), ParryAbility.counterDamage(p));
            }
            return;
        }

        // A copy of the caster raises the same blade the caster does: if the caster learned the
        // parry, the clone's guard turns its next blow aside outright, exactly like the player's.
        if (victim instanceof ShadowCloneEntity clone && ParryAbility.hasSword(clone)
                && ParryAbility.cloneGuardUp(clone)) {
            ParryAbility.consumeCloneGuard(clone);
            event.setCanceled(true);
            guardSparks(clone, true);
            if (attacker != null && attacker.isAlive()) {
                // The cut belongs to the copy that made it, not to nobody.
                attacker.hurt(clone.damageSources().thrown(clone, clone),
                        ParryAbility.counterDamage(clone.getOwner()));
            }
            return;
        }

        // A copy with both hands free uses the gentler guard its caster learned: Palm Block catches
        // a share of blows on the open palms, paid from the copy's own stamina, and answers the
        // striker. A weapon, tool or shield in either hand turns it off, exactly as for the caster.
        if (victim instanceof ShadowCloneEntity clone && attacker != null && !clone.isMeditating()
                && clone.getMainHandItem().isEmpty() && clone.getOffhandItem().isEmpty()) {
            INinjaData cloneData = CloneModes.dataOf(clone);
            if (cloneData != null && AbilityUnlocks.isUnlocked(cloneData, PalmBlockAbility.ID)) {
                float blockCost = Mastery.cost(cloneData, NarutoAbilities.PALM_BLOCK.get(),
                        PalmBlockAbility.BLOCK_STAMINA);
                if (clone.getRandom().nextFloat() < PalmBlockAbility.blockChance(cloneData)
                        && clone.getCloneStamina() >= blockCost && clone.useCloneStamina(blockCost)) {
                    event.setCanceled(true);
                    guardSparks(clone, false);
                    if (attacker.isAlive()) {
                        float counter = PalmBlockAbility.counterDamage(cloneData);
                        attacker.hurt(clone.damageSources().thrown(clone, clone), counter);
                        WorkerTrace.event(clone, "PALM_BLOCK",
                                "counter=" + String.format(java.util.Locale.ROOT, "%.1f", counter));
                    }
                    CloneCombatAI.ramBlockedAttacker(clone, attacker);
                    return;
                }
            }
        }

        // Great swords held up in a guard (right mouse button) take the edge off a blow instead of
        // turning it aside outright. The heavier blades also shrug off more of it and may send an
        // arrow back the way it came. Clones do the same with a blade in hand.
        if (victim.getMainHandItem().getItem() instanceof ComboSwordItem) {
            boolean holding = victim instanceof Player p && p.isUsingItem()
                    && p.getUseItem().getItem() instanceof ComboSwordItem;
            boolean cloneBlock = victim instanceof ShadowCloneEntity
                    && victim.getRandom().nextFloat() < 0.5f;
            if (holding || cloneBlock) {
                if (direct instanceof Projectile proj) {
                    if (victim.getRandom().nextFloat() < 0.35f) {
                        Vec3 motion = proj.getDeltaMovement();
                        proj.setDeltaMovement(motion.x * -1.0d, motion.y * -1.0d, motion.z * -1.0d);
                        proj.setOwner(victim);
                        event.setCanceled(true);
                        guardSparks(victim, true);
                        return;
                    }
                }
                // Absorb most of the hit, but never all of it.
                event.setAmount(event.getAmount() * GUARD_DAMAGE_LEFT);
                guardSparks(victim, true);
            }
        }

        if (!(victim instanceof Player p) || attacker == null || !PalmBlockAbility.isActive(p) || !PalmBlockAbility.hasEmptyHands(p)) {
            return;
        }
        INinjaData ninjaData = p.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
        if (p.getRandom().nextFloat() >= PalmBlockAbility.blockChance(ninjaData)
                || !payBlock(p, PalmBlockAbility.ID, PalmBlockAbility.BLOCK_STAMINA,
                PalmBlockAbility.BLOCK_REGEN_DELAY)) {
            return;
        }
        event.setCanceled(true);
        guardSparks(p, false);
        if (attacker.isAlive()) {
            attacker.hurt(p.damageSources().thrown(p, p), PalmBlockAbility.counterDamage(ninjaData));
        }
    }

    /**
     * The katana's guard.
     *
     * <p>The mod's own great swords raise a parry from their own {@code Item#use}, which the base
     * mod's katana cannot do: it is a plain {@code SwordItem} shipped in the base jar, so its right
     * click is handled by vanilla and does nothing. This hook is the missing trigger - a right click
     * with a katana in the main hand raises the same parry the heavy blades do, with the same node,
     * the same stamina and the same window.</p>
     *
     * <p>It is deliberately narrow: only blades of this mod's two namespaces, only in the main hand,
     * and never while a shield is carried, because a shield is the better guard and vanilla should
     * get the click. Blades that already raise their own guard (great swords, the bone blade) are
     * skipped so the parry is not charged twice.</p>
     */
    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        Player player = event.getEntity();
        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof SwordItem)) {
            return;
        }
        if (held.getItem() instanceof ComboSwordItem || held.getItem() instanceof BoneBladeItem) {
            return;
        }
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(held.getItem());
        if (id == null || !("narutomod".equals(id.getNamespace()) || "narutoaddon".equals(id.getNamespace()))) {
            return;
        }
        if (player.getMainHandItem().getItem() instanceof ShieldItem
                || player.getOffhandItem().getItem() instanceof ShieldItem) {
            return;
        }
        // Refuses on its own when the parry node is not learned, the stamina is short or the blade is
        // still recovering, so a refused click simply changes nothing.
        ParryAbility.raiseGuard(player);
    }

    /**
     * Tells the caster that the katana's right click is a guard now. The base mod's blade has no
     * tooltip of its own for this, and a move nobody can find is a move nobody uses.
     */
    @SubscribeEvent
    public static void onItemTooltip(net.minecraftforge.event.entity.player.ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (!(stack.getItem() instanceof SwordItem) || stack.getItem() instanceof ComboSwordItem
                || stack.getItem() instanceof BoneBladeItem) {
            return;
        }
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id == null || !"narutomod".equals(id.getNamespace())) {
            return;
        }
        event.getToolTip().add(Component.translatable("item.narutoaddon.katana.guard")
                .withStyle(ChatFormatting.GRAY));
    }

    /**
     * Runs the timed marks left on bodies: a wound that keeps bleeding, and a mind that has to come
     * back when the inner strike's count runs out.
     *
     * <p>The bleed is driven off the world clock rather than a per-entity timer. A wound mark is the
     * only state there is, so every body can be asked the same question - is the mark still in the
     * future, and has the clock reached the next beat - without anything having to remember when the
     * wound was made.</p>
     */
    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) {
            return;
        }
        long now = entity.level().getGameTime();
        CompoundTag data = entity.getPersistentData();

        long bleedUntil = data.getLong(CamelliaDanceAbility.BLEED_TAG);
        if (bleedUntil <= 0L) {
            return;
        }
        if (bleedUntil <= now) {
            data.remove(CamelliaDanceAbility.BLEED_TAG);
            data.remove(CamelliaDanceAbility.BLEED_BY_TAG);
            return;
        }
        if (now % BLEED_INTERVAL == 0L && entity.isAlive() && !entity.isSpectator()) {
            // The wound keeps no attacker - that is what stops it re-entering the cut hook that
            // opened it - so the owner written down at the cut is credited here instead. Without
            // this, a bleed that finished a mob dropped no experience at all.
            Player bleedOwner = null;
            if (entity.level() instanceof ServerLevel level && data.hasUUID(CamelliaDanceAbility.BLEED_BY_TAG)) {
                bleedOwner = level.getServer().getPlayerList()
                        .getPlayer(data.getUUID(CamelliaDanceAbility.BLEED_BY_TAG));
                com.sekwah.narutoaddon.util.KillCredit.credit(bleedOwner, entity);
            }
            entity.hurt(entity.damageSources().magic(),
                    com.sekwah.narutoaddon.util.ChakraScaling.scaleFlat(bleedOwner, BLEED_DAMAGE));
        }
    }

    /**
     * Takes the stamina one parry or one caught blow costs, after mastery, and refuses the block when
     * the bar cannot pay it - a guard is a thing the caster can be too spent to keep.
     */
    private static boolean payBlock(Player player, ResourceLocation abilityId, float baseCost, int regenDelay) {
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(null);
        if (ninjaData == null) {
            return false;
        }
        Ability ability = NarutoRegistries.ABILITIES == null ? null : NarutoAbilities.byId(abilityId);
        float cost = ability == null ? baseCost : Mastery.cost(ninjaData, ability, baseCost);
        if (ninjaData.getStamina() < cost) {
            return false;
        }
        ninjaData.useStamina(cost, regenDelay);
        return true;
    }

    /** The clash itself: a spark where the blow met the guard, and what a meeting like that sounds like. */
    private static void guardSparks(LivingEntity player, boolean blade) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        // A blade guards at the hand that holds it; a palm guard is both palms, so the spark is
        // thrown from the middle of the chest where the two of them meet.
        Vec3 guard = blade && player instanceof Player p
                ? JutsuEffects.handPosition(p)
                : player.position().add(0.0d, player.getBbHeight() * 0.75d, 0.0d);
        level.sendParticles(ParticleTypes.CRIT, guard.x, guard.y, guard.z,
                10, blade ? 0.2d : 0.35d, 0.2d, blade ? 0.2d : 0.35d, 0.05d);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                blade ? SoundEvents.SHIELD_BLOCK : SoundEvents.PLAYER_ATTACK_NODAMAGE,
                SoundSource.PLAYERS, 0.8f, blade ? 1.2f : 1.0f);
    }
}
