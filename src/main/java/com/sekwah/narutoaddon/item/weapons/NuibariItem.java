package com.sekwah.narutoaddon.item.weapons;

import com.sekwah.narutoaddon.friends.Friends;
import com.sekwah.narutoaddon.item.ComboSwordItem;
import com.sekwah.narutoaddon.item.NinjaTier;
import com.sekwah.narutoaddon.util.WeaponArtDamage;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.particles.ParticleTypes;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Nuibari: a thin needle of a blade that threads its victims together. A swing pierces everyone
 * standing on the line of sight, marks them with a thread that bleeds for a short while, and the
 * right click fires a reinforced needle. Sneaking while right-clicking instead fires one needle at
 * every enemy around the caster, up to ten of them, at five times the single needle's interval.
 */
public class NuibariItem extends SwordItem {

    /** NBT key holding the kill count of the blade. */
    public static final String KILLS_TAG = "narutomod:kills";

    /** Skill-tree key that gates the needle and the volley; the line swing stays a plain attack. */
    public static final String ART_UNLOCK = "mechanic:nuibari_art";

    /** Persistent data key marking a threaded victim, game time the thread snaps. */
    public static final String THREAD_TAG = "narutomod:nuibari_thread_until";

    /** Persistent data key holding the bleed damage the thread was set with. */
    public static final String THREAD_DMG_TAG = "narutomod:nuibari_bleed";

    /** Who threaded the victim, so a bleed that finishes them still counts as that player's kill. */
    public static final String THREAD_BY_TAG = "narutomod:nuibari_thread_by";

    /**
     * Marks the body a Nuibari blow is being struck on, for exactly as long as that blow resolves.
     * The deaths of the line swing, the needle, the volley and the bleed are all counted from it.
     */
    public static final String BLOW_BY_TAG = "narutomod:nuibari_blow_by";

    /** How long a thread holds, in ticks. */
    public static final int THREAD_DURATION = 100;

    /** Bleed damage dealt by a fresh thread every 20 ticks, and how far it grows. */
    public static final float BLEED_DAMAGE = 2.0f;
    public static final float MAX_BLEED_DAMAGE = 6.0f;

    /** Base needle damage on right click, its growth and its ceiling. */
    public static final float NEEDLE_BASE_DAMAGE = 12.0f;
    public static final float NEEDLE_MAX_DAMAGE = 50.0f;

    /** Bonus the needle deals to a victim that is already threaded. */
    public static final float NEEDLE_THREAD_BONUS = 15.0f;

    /** Reach of both the swing and the needle. */
    public static final double RANGE = 16.0d;

    /** Kills that take the blade from its base to its ceiling. */
    public static final int KILLS_CAP = 4000;

    /** Extra line damage the blade earns as it is fed, up to this much. */
    public static final float MAX_LINE_BONUS = 12.0f;

    /** Ticks between needles: the interval keeps its DPS in line with the other great swords. */
    public static final int NEEDLE_COOLDOWN = 10;

    /** Stamina one needle costs. */
    public static final float NEEDLE_STAMINA_COST = 5.0f;

    /** Reach of the sneak volley, how many bodies it can thread and its interval. */
    public static final double VOLLEY_RANGE = 10.0d;
    public static final int VOLLEY_MAX_NEEDLES = 10;
    public static final int VOLLEY_COOLDOWN = NEEDLE_COOLDOWN * 5;

    public NuibariItem(Properties properties) {
        super(NinjaTier.GREAT_SWORD, 6, -2.0f, properties);
    }

    /** @return how many kills this blade has taken. */
    public static int getKills(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? 0 : tag.getInt(KILLS_TAG);
    }

    /** Records one more kill on the blade. */
    public static void addKill(ItemStack stack) {
        CompoundTag tag = stack.getOrCreateTag();
        tag.putInt(KILLS_TAG, getKills(stack) + 1);
    }

    /**
     * Strikes {@code victim} with a Nuibari blow and keeps the caster written on it for exactly as
     * long as the blow takes to resolve.
     *
     * <p>Whether a blow is fatal cannot be guessed from its raw amount: armour, enchantments,
     * resistance and absorption all cut it inside {@code hurt}, so a body that survived the hit was
     * being counted as killed. Nor can it be read off the damage source alone - the thread bleeds
     * through the anonymous magic source on purpose. The mark is therefore read back by
     * {@code NuibariEvents} from the death event, which only fires for a body that really went down
     * and only while the mark of <em>this</em> blow is still on it; a fire tick or another
     * attacker's arrow never carries it, so their kills are not counted.</p>
     *
     * @param player the caster the blow belongs to
     * @param victim the body being struck
     * @param source the damage source, which decides mitigation and the death message
     * @param damage the damage before the victim's defences
     */
    public static void strike(Player player, LivingEntity victim, DamageSource source, float damage) {
        CompoundTag data = victim.getPersistentData();
        data.putUUID(BLOW_BY_TAG, player.getUUID());
        try {
            victim.hurt(source, damage);
        } finally {
            data.remove(BLOW_BY_TAG);
        }
    }

    /** Damage a needle currently deals. */
    public float needleDamage(ItemStack stack) {
        float ratio = Math.min(1.0f, getKills(stack) / (float) KILLS_CAP);
        return NEEDLE_BASE_DAMAGE + (NEEDLE_MAX_DAMAGE - NEEDLE_BASE_DAMAGE) * ratio;
    }

    /** Extra damage a line pierce earns from the blade's kill count. */
    public static float lineBonus(ItemStack stack) {
        float ratio = Math.min(1.0f, getKills(stack) / (float) KILLS_CAP);
        return MAX_LINE_BONUS * ratio;
    }

    /** Bleed a fresh thread carries, growing with the blade's kill count. */
    public static float bleedDamage(ItemStack stack) {
        float ratio = Math.min(1.0f, getKills(stack) / (float) KILLS_CAP);
        return BLEED_DAMAGE + (MAX_BLEED_DAMAGE - BLEED_DAMAGE) * ratio;
    }

    /**
     * Piercing swing: every valid enemy on the line of sight up to {@link #RANGE} blocks is cut,
     * marked with a thread and bleeds. Friends and the caster's own side are skipped.
     */
    public static void performAttack(Player player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        ItemStack stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof NuibariItem)) {
            return;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F);

        BlockHitResult wall = player.level().clip(new ClipContext(eye, eye.add(look.scale(RANGE)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        double reach = RANGE;
        if (wall.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
            reach = Math.min(RANGE, wall.getLocation().distanceTo(eye));
        }

        AABB search = new AABB(eye, eye.add(look.scale(reach))).inflate(1.5d);
        List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class, search,
                e -> e != player && e.isAlive() && !e.isSpectator() && !e.isRemoved());

        List<LivingEntity> targets = new ArrayList<>();
        for (LivingEntity candidate : candidates) {
            if (Friends.isOwnSide(player, candidate)) {
                continue;
            }
            if (candidate instanceof Player other && (other.isCreative() || other.isSpectator())) {
                continue;
            }
            Vec3 centre = candidate.position().add(0.0d, candidate.getBbHeight() * 0.5d, 0.0d);
            Vec3 to = centre.subtract(eye);
            double along = to.dot(look);
            if (along <= 0.0d || along > reach) {
                continue;
            }
            if (to.subtract(look.scale(along)).length() > 1.25d) {
                continue;
            }
            targets.add(candidate);
        }
        targets.sort(Comparator.comparingDouble(e -> e.position().add(0, e.getBbHeight() * 0.5, 0).subtract(eye).dot(look)));

        float damage = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE) + lineBonus(stack);
        float bleed = bleedDamage(stack);
        long now = level.getGameTime();
        for (LivingEntity target : targets) {
            // The line is a sweep, so it pays the spread slice: the first body also carries the
            // ordinary weapon slice from its melee mark, and the rest would otherwise get none.
            strike(player, target, player.damageSources().playerAttack(player),
                    WeaponArtDamage.spread(target, damage));
            target.getPersistentData().putLong(THREAD_TAG, now + THREAD_DURATION);
            target.getPersistentData().putFloat(THREAD_DMG_TAG, bleed);
            target.getPersistentData().putUUID(THREAD_BY_TAG, player.getUUID());
        }

        // END_ROD trail along the pierced line.
        for (double d = 0.0d; d <= reach; d += 0.5d) {
            Vec3 p = eye.add(look.scale(d));
            level.sendParticles(ParticleTypes.END_ROD, p.x, p.y, p.z, 1, 0.02d, 0.02d, 0.02d, 0.0d);
        }
    }

    /**
     * Right click fires an enhanced needle along the gaze: stamina and a short interval are its only
     * price.
     */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        // The needle and the volley are a main-hand art: an off-hand click is passed on, so the
        // unlock gate cannot be sidestepped by holding the blade in the other hand.
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResultHolder.pass(stack);
        }
        if (level.isClientSide) {
            return InteractionResultHolder.success(stack);
        }
        if (!(level instanceof ServerLevel serverLevel)) {
            return InteractionResultHolder.pass(stack);
        }
        if (!ComboSwordItem.hasArtUnlock(player, stack, ART_UNLOCK)) {
            return InteractionResultHolder.fail(stack);
        }
        // The interval is checked here as well: the server already refuses a right-click on an item
        // that is cooling down, but the volley is also reached from code that is not a click.
        if (player.getCooldowns().isOnCooldown(stack.getItem())) {
            return InteractionResultHolder.fail(stack);
        }
        com.sekwah.narutoaddon.capabilities.INinjaData ninjaData = player.getCapability(
                com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        if (ninjaData == null || ninjaData.getStamina() < NEEDLE_STAMINA_COST) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughstamina",
                    stack.getHoverName()).withStyle(ChatFormatting.RED), true);
            return InteractionResultHolder.fail(stack);
        }
        if (player.isShiftKeyDown()) {
            return volley(serverLevel, player, stack, ninjaData);
        }
        ninjaData.useStamina(NEEDLE_STAMINA_COST, 10);

        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F);

        BlockHitResult wall = level.clip(new ClipContext(eye, eye.add(look.scale(RANGE)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        double reach = RANGE;
        if (wall.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
            reach = Math.min(RANGE, wall.getLocation().distanceTo(eye));
        }

        AABB search = new AABB(eye, eye.add(look.scale(reach))).inflate(1.0d);
        LivingEntity target = null;
        double nearestAlong = Double.MAX_VALUE;
        for (LivingEntity candidate : serverLevel.getEntitiesOfClass(LivingEntity.class, search,
                e -> e != player && e.isAlive() && !e.isSpectator() && !e.isRemoved())) {
            if (Friends.isOwnSide(player, candidate)) {
                continue;
            }
            if (candidate instanceof Player other && (other.isCreative() || other.isSpectator())) {
                continue;
            }
            Vec3 centre = candidate.position().add(0.0d, candidate.getBbHeight() * 0.5d, 0.0d);
            Vec3 to = centre.subtract(eye);
            double along = to.dot(look);
            if (along <= 0.0d || along > reach) {
                continue;
            }
            if (to.subtract(look.scale(along)).length() > 0.75d) {
                continue;
            }
            if (along < nearestAlong) {
                nearestAlong = along;
                target = candidate;
            }
        }

        for (double d = 0.0d; d <= reach; d += 0.25d) {
            Vec3 p = eye.add(look.scale(d));
            serverLevel.sendParticles(ParticleTypes.END_ROD, p.x, p.y, p.z, 1, 0.02d, 0.02d, 0.02d, 0.0d);
        }

        if (target != null) {
            long now = serverLevel.getGameTime();
            boolean threaded = target.getPersistentData().getLong(THREAD_TAG) > now;
            float damage = needleDamage(stack) + (threaded ? NEEDLE_THREAD_BONUS : 0.0f);
            strike(player, target, player.damageSources().playerAttack(player),
                    WeaponArtDamage.spread(target, damage));
            if (threaded) {
                target.getPersistentData().putLong(THREAD_TAG, now + THREAD_DURATION);
                target.getPersistentData().putFloat(THREAD_DMG_TAG, bleedDamage(stack));
                target.getPersistentData().putUUID(THREAD_BY_TAG, player.getUUID());
            }
        }
        // The needle has an interval: without one an endlessly fed blade could be clicked faster
        // than any other great sword swings, which broke the DPS parity of the seven.
        player.getCooldowns().addCooldown(stack.getItem(), NEEDLE_COOLDOWN);

        return InteractionResultHolder.consume(stack);
    }

    /**
     * Sneak right-click: one needle for every enemy in reach, up to ten, each paid for and each
     * threading its victim. Five times the interval of the single needle is the price of hitting a
     * whole crowd at once.
     */
    private static InteractionResultHolder<ItemStack> volley(ServerLevel level, Player player,
                                                             ItemStack stack,
                                                             com.sekwah.narutoaddon.capabilities.INinjaData ninjaData) {
        // One needle per body, never one body counted twice. The list is keyed by entity id so a
        // target that the level reports more than once (odd hitboxes, multi-part mobs, modded
        // entities) still gets exactly one needle - the volley is spread, not stacked on the
        // nearest thing.
        Map<Integer, LivingEntity> unique = new LinkedHashMap<>();
        for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(VOLLEY_RANGE),
                e -> e != player && e.isAlive() && !e.isSpectator() && !e.isRemoved()
                        && e.distanceToSqr(player) <= VOLLEY_RANGE * VOLLEY_RANGE)) {
            if (canHit(player, candidate)) {
                unique.putIfAbsent(candidate.getId(), candidate);
            }
        }
        List<LivingEntity> targets = new ArrayList<>(unique.values());
        targets.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));

        int affordable = (int) (ninjaData.getStamina() / NEEDLE_STAMINA_COST);
        int shots = Math.min(VOLLEY_MAX_NEEDLES, Math.min(targets.size(), affordable));
        if (shots <= 0) {
            return InteractionResultHolder.fail(stack);
        }
        ninjaData.useStamina(NEEDLE_STAMINA_COST * shots, 10);

        Vec3 eye = player.getEyePosition();
        long now = level.getGameTime();
        float bleed = bleedDamage(stack);
        float needle = ((NuibariItem) stack.getItem()).needleDamage(stack);
        Set<Integer> struck = new HashSet<>();
        for (LivingEntity target : targets) {
            if (struck.size() >= shots) {
                break;
            }
            if (!struck.add(target.getId())) {
                continue;
            }
            boolean threaded = target.getPersistentData().getLong(THREAD_TAG) > now;
            float damage = needle + (threaded ? NEEDLE_THREAD_BONUS : 0.0f);
            strike(player, target, player.damageSources().playerAttack(player),
                    WeaponArtDamage.spread(target, damage));
            target.getPersistentData().putLong(THREAD_TAG, now + THREAD_DURATION);
            target.getPersistentData().putFloat(THREAD_DMG_TAG, bleed);
            target.getPersistentData().putUUID(THREAD_BY_TAG, player.getUUID());
            needleTrail(level, eye,
                    target.position().add(0.0d, target.getBbHeight() * 0.5d, 0.0d));
        }

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_SWEEP,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 1.4f);
        player.getCooldowns().addCooldown(stack.getItem(), VOLLEY_COOLDOWN);
        player.swing(InteractionHand.MAIN_HAND);
        return InteractionResultHolder.consume(stack);
    }

    /** @return whether the volley may thread this body. */
    private static boolean canHit(Player player, LivingEntity target) {
        if (target == player || target.isRemoved() || !target.isAlive() || target.isSpectator()) {
            return false;
        }
        if (target instanceof Player other && (other.isCreative() || other.isSpectator())) {
            return false;
        }
        return !Friends.isOwnSide(player, target);
    }

    /** END_ROD trail of one needle, from the caster's eyes to the body it found. */
    private static void needleTrail(ServerLevel level, Vec3 from, Vec3 to) {
        Vec3 line = to.subtract(from);
        double length = line.length();
        if (length < 1.0E-4d) {
            return;
        }
        Vec3 step = line.scale(1.0d / length);
        for (double d = 0.0d; d <= length; d += 0.5d) {
            Vec3 p = from.add(step.scale(d));
            level.sendParticles(ParticleTypes.END_ROD, p.x, p.y, p.z, 1, 0.02d, 0.02d, 0.02d, 0.0d);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        int kills = getKills(stack);
        tooltip.add(Component.translatable("item.narutoaddon.nuibari.kills",
                Component.literal(String.valueOf(kills)).withStyle(ChatFormatting.GOLD),
                Component.literal(String.valueOf(Math.round(lineBonus(stack) * 10.0f) / 10.0f)).withStyle(ChatFormatting.RED))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.nuibari.line")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.nuibari.needle",
                Component.literal(String.valueOf(Math.round(needleDamage(stack) * 10.0f) / 10.0f)).withStyle(ChatFormatting.YELLOW))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.nuibari.needle_info",
                Math.round(NEEDLE_STAMINA_COST),
                NEEDLE_COOLDOWN / 20.0f)
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.nuibari.volley",
                (int) VOLLEY_RANGE, VOLLEY_MAX_NEEDLES, Math.round(NEEDLE_STAMINA_COST),
                VOLLEY_COOLDOWN / 20.0f)
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("item.narutoaddon.nuibari.thread",
                Math.round(bleedDamage(stack) * 10.0f) / 10.0f)
                .withStyle(ChatFormatting.GRAY));
    }
}