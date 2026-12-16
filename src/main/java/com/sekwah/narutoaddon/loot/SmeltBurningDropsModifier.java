package com.sekwah.narutoaddon.loot;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sekwah.narutoaddon.damagetypes.NarutoDamageTypes;
import com.sekwah.narutoaddon.events.AmaterasuEvents;
import com.sekwah.narutoaddon.util.Smeltable;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraftforge.common.loot.LootModifier;
import org.jetbrains.annotations.NotNull;

/**
 * Roasts whatever a body was carrying when fire, rather than a blade, killed it.
 *
 * <p>Vanilla already turns a burning animal's meat into steaks: the animal loot tables carry a
 * {@code furnace_smelt} function conditioned on {@code entity_properties.flags.is_on_fire}, and that
 * flag is simply {@code Entity#isOnFire()}, i.e. "has vanilla fire ticks". Fire breath now sets them
 * before it deals its damage, which is why a boar it kills drops cooked pork. The black flame of
 * Amaterasu deliberately never does - it clears the vanilla fire on ignition and burns on its own
 * timer instead, so water, rain and a fire resistance potion cannot put it out - and its victims
 * would fall back to raw meat.</p>
 *
 * <p>Two more things this modifier covers that the vanilla function cannot. Modded mobs often have
 * loot tables without any {@code furnace_smelt} function at all, so even a burning body of theirs
 * drops raw meat; and a kill can land while the fire is still only a damage type, without a single
 * fire tick left on the corpse. Both are recognised here: the death damage source of one of the
 * addon's fire techniques (or of ordinary vanilla fire) is enough, as is {@code isOnFire()} or the
 * black flame's own tag.</p>
 *
 * <p>It works inside the loot roll, not on the drops afterwards: the corpse is in
 * {@code THIS_ENTITY}, and only a death roll carries a {@code DAMAGE_SOURCE}, so a chest opened by a
 * player who happens to be burning is left alone. Food stacks that a furnace would change are
 * replaced by their cooking result, counts multiplied exactly like vanilla's {@code furnace_smelt}
 * function does it.</p>
 *
 * <p>The hook is a {@link LootModifier} rather than {@code LivingDropsEvent} on purpose: drops
 * spawned after the roll can be intercepted before they ever become item entities (the pack's
 * telekinesis enchantment moves generated stacks to the killer inside the roll), while the roll
 * itself always passes through here.</p>
 */
public class SmeltBurningDropsModifier extends LootModifier {

    public static final Codec<SmeltBurningDropsModifier> CODEC = RecordCodecBuilder.create(instance ->
            codecStart(instance).apply(instance, SmeltBurningDropsModifier::new));

    public SmeltBurningDropsModifier(LootItemCondition[] conditions) {
        super(conditions);
    }

    @NotNull
    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> generatedLoot, LootContext context) {
        if (generatedLoot.isEmpty() || !context.hasParam(LootContextParams.DAMAGE_SOURCE)) {
            // A chest, a fishing catch or a gift has no dying body behind it.
            return generatedLoot;
        }
        Entity entity = context.getParamOrNull(LootContextParams.THIS_ENTITY);
        if (!(entity instanceof LivingEntity body)) {
            return generatedLoot;
        }
        DamageSource source = context.getParamOrNull(LootContextParams.DAMAGE_SOURCE);
        if (!roasts(body, source)) {
            return generatedLoot;
        }
        ServerLevel level = context.getLevel();
        for (int index = 0; index < generatedLoot.size(); index++) {
            ItemStack stack = generatedLoot.get(index);
            if (stack.isEmpty()) {
                continue;
            }
            ItemStack cooked = Smeltable.result(level, stack);
            if (cooked.isEmpty()) {
                continue;
            }
            // Only a meal is roasted here: the flame cooks food, it does not turn ore into ingots in
            // some other mod's drop list. A raw item that only becomes edible once cooked still
            // counts as food - some mods make the raw variant inedible.
            if (!stack.isEdible() && !cooked.isEdible()) {
                continue;
            }
            // Same arithmetic as vanilla's furnace_smelt: a recipe that yields several per item
            // keeps its yield, and a stack of two beef stays a stack of two steaks. Counts travel as
            // a byte on an ItemStack, so the product is kept inside that range.
            int count = Math.min(127, stack.getCount() * cooked.getCount());
            generatedLoot.set(index, cooked.copyWithCount(count));
        }
        return generatedLoot;
    }

    /**
     * Whether this death counts as "burnt to death" for the purpose of cooking the drops: the body
     * is still on vanilla fire, it carries the black flame, or the killing blow itself was fire.
     */
    private static boolean roasts(LivingEntity body, DamageSource source) {
        if (body.isOnFire() || AmaterasuEvents.isBurning(body)) {
            return true;
        }
        if (source == null) {
            return false;
        }
        return source.is(DamageTypes.IN_FIRE)
                || source.is(DamageTypes.ON_FIRE)
                || source.is(DamageTypes.LAVA)
                || source.is(DamageTypes.HOT_FLOOR)
                || source.is(NarutoDamageTypes.FIRE_BREATH)
                || source.is(NarutoDamageTypes.AMATERASU)
                || source.is(NarutoDamageTypes.FIREBALL);
    }

    @Override
    public Codec<? extends net.minecraftforge.common.loot.IGlobalLootModifier> codec() {
        return CODEC;
    }
}
