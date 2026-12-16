package com.sekwah.narutoaddon.abilities.jutsus;

import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.abilities.Ability;
import com.sekwah.narutoaddon.abilities.ModeResourceCurve;
import com.sekwah.narutoaddon.abilities.mastery.Mastery;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.config.NarutoConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

import java.util.UUID;

/**
 * A Truth-Seeking Orb folded into a weapon and worn as a second skin.
 *
 * <p>The black matter of an orb is shaped around the caster's arms: every blow lands with the weight
 * of it, and a share of whatever comes back is swallowed before it reaches the body. It is the
 * aggressive half of the three orb techniques - the throw is range, the guard is defence, this is
 * the brawl - and it is paid for in orbs on a mastery-scaled interval (eight seconds an orb at no
 * mastery, twenty at full), so a caster who keeps it on through a long fight will run the mode
 * dry.</p>
 *
 * <p>The damage bonus is a transient attribute modifier with a stable id, so re-applying it every
 * tick while the stance is up can never stack it; the mastery-scaled damage reduction is applied by
 * {@code events/SixPathsEvents}, which sees the hits. The old flat +4 attack speed is now the
 * auxiliary row (+3 at full mastery) of {@link com.sekwah.narutoaddon.abilities.ModeHasteRules},
 * summed with the body and eye rather than replacing them.</p>
 */
public class GudodamaFormAbility extends Ability implements Ability.Toggled, Ability.HandleEnded {

    /** Holding shaped nothing is quiet work. */
    @Override
    public int noiseRadius() {
        return 0;
    }

    public static final ResourceLocation ID = new ResourceLocation(NarutoAddonMod.MOD_ID, "gudodama_form");

    /** Extra melee damage the shape adds while it is held, at no and full mastery. */
    private static final double DAMAGE_BONUS_BASE = 3.0d;
    private static final double DAMAGE_BONUS_MAX = 4.5d;

    /** Extra knockback the shape adds while it is held, at no and full mastery. */
    private static final double KNOCKBACK_BONUS_BASE = 3.0d;
    private static final double KNOCKBACK_BONUS_MAX = 4.5d;

    /** Share of incoming damage swallowed by the shape, at no and full mastery. */
    // The live base is 15%; keep 0% mastery unchanged and raise the cap to the requested 30%.
    private static final float DAMAGE_ABSORPTION_BASE = 0.15f;
    private static final float DAMAGE_ABSORPTION_MAX = 0.30f;

    /** A stable id, so the same modifier is added and taken off rather than stacking. */
    private static final UUID DAMAGE_MODIFIER_ID = UUID.fromString("4a7c2e91-6b3d-4f58-8e21-9c5d0a7f3b64");
    private static final UUID KNOCKBACK_MODIFIER_ID = UUID.fromString("4a7c2e91-6b3d-4f58-8e21-9c5d0a7f3b66");

    /**
     * Ticks one orb lasts while the shape is worn, at no mastery and at full mastery.
     *
     * <p>An unmastered caster gets eight seconds out of an orb; a mastered one holds the
     * same orb for twenty seconds. The stock itself is not touched, so the whole halo
     * lasts two and a half times longer once the shape is practised.</p>
     */
    private static final int ORB_INTERVAL_BASE = 160;
    private static final int ORB_INTERVAL_MAX = 400;

    /** Tick the next orb is due. Written on the caster so the cost follows the stance, not the tick count. */
    public static final String NEXT_ORB_TAG = "narutomod:gudodama_form_next";

    @Override
    public ActivationType activationType() {
        return ActivationType.TOGGLE;
    }

    @Override
    public boolean canStartToggle(Player player, INinjaData ninjaData) {
        if (!super.canStartToggle(player, ninjaData)) {
            return false;
        }
        // Folding the orb into a body feeds the mode and the Six Paths that hold it up once. The
        // form drains on the curve, so the opening is read as mid class. The strain key must be the
        // toggle's own id (gudodama_form), not the curve alias "gudodama", or tickModeStrain cools
        // the entry to zero and the strain never accumulates.
        ninjaData.addModeStrainSeconds(ID, 2.0f);
        ninjaData.addModeStrainSeconds(new ResourceLocation("narutoaddon", "six_paths_mode"), 1.0f);
        return true;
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
        if (SixPathsModeAbility.orbs(player) <= 0) {
            player.displayClientMessage(Component.translatable("jutsu.fail.gudodama.no_orbs",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW))
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        // The shape adds its own rising drain on top of the Six Paths body holding it up.
        float cost = ModeResourceCurve.currentUpkeepPerTick(ID, ninjaData);
        if (ninjaData.getChakra() < cost) {
            player.displayClientMessage(Component.translatable("jutsu.fail.notenoughchakra",
                    Component.translatable(this.getTranslationKey(ninjaData)).withStyle(ChatFormatting.YELLOW)), true);
            return false;
        }
        ninjaData.useChakra(cost, 0);
        return true;
    }

    @Override
    public void performServer(Player player, INinjaData ninjaData, int ticksActive) {
        this.recordMasteryCredit(player, ninjaData, MASTERY_CREDIT_PER_TICK);
        applyShape(player, ninjaData);
        payOrb(player, ninjaData);
        ninjaData.setGudodamaForm(true);
        if (player.tickCount % 4 == 0 && player.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.SQUID_INK, player.getX(),
                    player.getY() + player.getBbHeight() * 0.6d, player.getZ(),
                    3, 0.35d, 0.5d, 0.35d, 0.01d);
        }
    }

    /** Re-applied every tick, so mastery growth is applied and a lost modifier comes back. */
    private static void applyShape(Player player, INinjaData ninjaData) {
        // Damage is the mode-wide percent in ModePower; the orb form keeps its knockback and shape.
        setModifier(player.getAttribute(Attributes.ATTACK_KNOCKBACK), KNOCKBACK_MODIFIER_ID,
                "narutomod:gudodama_form",
                Mastery.scaled(ninjaData, ID, (float) KNOCKBACK_BONUS_BASE, (float) KNOCKBACK_BONUS_MAX),
                AttributeModifier.Operation.ADDITION);
    }

    /** Replaces a mastery-scaled modifier without changing its stable id or stacking it. */
    private static void setModifier(AttributeInstance attribute, UUID id, String name, double amount,
                                    AttributeModifier.Operation operation) {
        if (attribute == null) {
            return;
        }
        AttributeModifier existing = attribute.getModifier(id);
        if (existing != null && Math.abs(existing.getAmount() - amount) < 1.0E-6d) {
            return;
        }
        if (existing != null) {
            attribute.removeModifier(id);
        }
        attribute.addTransientModifier(new AttributeModifier(id, name, amount, operation));
    }

    /** @return the multiplier applied to incoming damage after the shape swallows its share. */
    public static float incomingDamageFactor(INinjaData ninjaData) {
        float absorbed = Mastery.scaled(ninjaData, ID, DAMAGE_ABSORPTION_BASE, DAMAGE_ABSORPTION_MAX);
        return 1.0f - absorbed;
    }

    /** @return the flat melee damage the worn shape adds, shared by the caster and their clones. */
    public static double damageBonus(INinjaData ninjaData) {
        return Mastery.scaled(ninjaData, ID,
                (float) DAMAGE_BONUS_BASE, (float) DAMAGE_BONUS_MAX);
    }

    /**
     * Takes an orb once the worn ticks run out. The due tick lives on the caster, so the first orb
     * is paid only after a full interval of holding the shape and the next is never paid early.
     *
     * <p>The interval is mastery-scaled, so a caster who improves the shape gets more wear out of
     * the same orb without any change to the orb stock or the chakra upkeep.</p>
     */
    public static int orbIntervalTicks(INinjaData ninjaData) {
        return Mastery.scaledInt(ninjaData, ID, ORB_INTERVAL_BASE, ORB_INTERVAL_MAX);
    }

    private static void payOrb(Player player, INinjaData ninjaData) {
        CompoundTag data = player.getPersistentData();
        long now = player.level().getGameTime();
        int interval = orbIntervalTicks(ninjaData);
        if (!data.contains(NEXT_ORB_TAG)) {
            data.putLong(NEXT_ORB_TAG, now + interval);
            return;
        }
        if (now < data.getLong(NEXT_ORB_TAG)) {
            return;
        }
        SixPathsModeAbility.spendOrb(player);
        data.putLong(NEXT_ORB_TAG, now + interval);
    }

    /** The shape is mastered by the time it is worn, so the tick credit is paid from the upkeep. */
    @Override
    public void recordMastery(Player player, INinjaData ninjaData) {
    }

    @Override
    public void performToggleClient(Player player, INinjaData ninjaData) {
        // The attribute is synced from the server; there is nothing to shape on the client.
    }

    @Override
    public void handleAbilityEnded(Player player, INinjaData ninjaData, int ticksActive) {
        ninjaData.resetModeElapsed(ID);
        // Closing the stance ends this hold; the next opening starts at the cheap base of the curve.
        AttributeInstance attack = player.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attack != null) {
            attack.removeModifier(DAMAGE_MODIFIER_ID);
        }
        // ModeHasteRules drops the auxiliary contribution on the next tick when the form closes.
        AttributeInstance knockback = player.getAttribute(Attributes.ATTACK_KNOCKBACK);
        if (knockback != null) {
            knockback.removeModifier(KNOCKBACK_MODIFIER_ID);
        }
        player.getPersistentData().remove(NEXT_ORB_TAG);
        ninjaData.setGudodamaForm(false);
    }

    /** @return whether the shape is currently worn, asked by the damage hook in {@code SixPathsEvents}. */
    public static boolean isActive(INinjaData ninjaData) {
        return ToggleState.isActive(ninjaData, ID);
    }
}
