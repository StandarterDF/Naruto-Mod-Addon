package com.sekwah.narutoaddon.triggers;

import com.google.gson.JsonObject;
import com.sekwah.narutoaddon.abilities.ToggleState;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import net.minecraft.advancements.critereon.AbstractCriterionTriggerInstance;
import net.minecraft.advancements.critereon.ContextAwarePredicate;
import net.minecraft.advancements.critereon.DeserializationContext;
import net.minecraft.advancements.critereon.SimpleCriterionTrigger;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;

/**
 * Fired when a technique's mastery passes a level, so achievements can ask for "good" rather than
 * "used once".
 *
 * <p>{@code "level"} is a percentage (0-100) and an instance matches when the mastery is at least
 * that high - that keeps the JSON readable and independent of the curve. {@code "ability"} narrows
 * it to one technique; without it, any technique reaching the level counts.</p>
 *
 * <p>{@code "while_mode"} narrows it further to a body state the caster has to be in at that very
 * moment. Achievements such as "reach 95% mastery on the path of the Eight Gates" use it so that
 * the threshold of any unrelated technique does not complete them: the eight gates are counted
 * from the body, every other mode is read as a running stance.</p>
 */
public class MasteryTrigger extends SimpleCriterionTrigger<MasteryTrigger.TriggerInstance> {

    /** The gates are a counter rather than a toggle, so they are named here instead of in a registry. */
    private static final String EIGHT_GATES = "eight_gates";

    @Override
    public ResourceLocation getId() {
        return NarutoTriggers.MASTERY_ID;
    }

    @Override
    protected TriggerInstance createInstance(JsonObject json, ContextAwarePredicate player,
                                             DeserializationContext context) {
        ResourceLocation ability = json.has("ability")
                ? ResourceLocation.tryParse(json.get("ability").getAsString())
                : null;
        String whileMode = json.has("while_mode") && !json.get("while_mode").isJsonNull()
                ? json.get("while_mode").getAsString()
                : null;
        int level = json.has("level") ? json.get("level").getAsInt() : 0;
        return new TriggerInstance(ability, whileMode, level, player);
    }

    public void trigger(ServerPlayer player, ResourceLocation ability, int level) {
        this.trigger(player, instance -> instance.matches(player, ability, level));
    }

    public static class TriggerInstance extends AbstractCriterionTriggerInstance {

        @Nullable
        private final ResourceLocation ability;

        @Nullable
        private final String whileMode;

        private final int level;

        public TriggerInstance(@Nullable ResourceLocation ability, @Nullable String whileMode,
                               int level, ContextAwarePredicate player) {
            super(NarutoTriggers.MASTERY_ID, player);
            this.ability = ability;
            this.whileMode = whileMode;
            this.level = level;
        }

        public boolean matches(ServerPlayer player, ResourceLocation mastered, int actualLevel) {
            if (this.ability != null && !this.ability.equals(mastered)) {
                return false;
            }
            if (actualLevel < this.level) {
                return false;
            }
            return this.whileMode == null || isModeRunning(player, this.whileMode);
        }

        /**
         * Whether the caster is inside the named mode right now. The gates never sit in a toggle set
         * (they are opened one at a time and counted), so they are read from the body itself.
         */
        private static boolean isModeRunning(ServerPlayer player, String mode) {
            INinjaData data = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
            if (data == null) {
                return false;
            }
            if (EIGHT_GATES.equals(mode) || EIGHT_GATES.equals(pathOf(mode))) {
                return data.getGateCount() > 0;
            }
            ResourceLocation id = mode.indexOf(':') >= 0
                    ? ResourceLocation.tryParse(mode)
                    : new ResourceLocation("narutoaddon", mode);
            return ToggleState.isActive(data, id);
        }

        private static String pathOf(String mode) {
            ResourceLocation id = ResourceLocation.tryParse(mode);
            return id != null ? id.getPath() : mode;
        }
    }
}
