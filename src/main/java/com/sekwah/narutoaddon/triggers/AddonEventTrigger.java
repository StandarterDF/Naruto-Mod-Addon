package com.sekwah.narutoaddon.triggers;

import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import net.minecraft.advancements.critereon.AbstractCriterionTriggerInstance;
import net.minecraft.advancements.critereon.ContextAwarePredicate;
import net.minecraft.advancements.critereon.DeserializationContext;
import net.minecraft.advancements.critereon.SimpleCriterionTrigger;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.function.Predicate;

/**
 * Fires named server-side events for the addon's advancements.
 *
 * <p>An instance always names an {@code event}, such as {@code "mode_activated"}, and may narrow it
 * with {@code "value"}, such as {@code "sage_mode"}. Leaving {@code value} out accepts every value
 * of that event, which keeps related advancement criteria compact.</p>
 */
public final class AddonEventTrigger extends SimpleCriterionTrigger<AddonEventTrigger.TriggerInstance> {

    public static final AddonEventTrigger INSTANCE = new AddonEventTrigger();

    private AddonEventTrigger() {
    }

    @Override
    public ResourceLocation getId() {
        return NarutoTriggers.ADDON_EVENT_ID;
    }

    @Override
    protected TriggerInstance createInstance(JsonObject json, ContextAwarePredicate player,
                                             DeserializationContext context) {
        if (!json.has("event")) {
            throw new JsonSyntaxException("Missing event in addon_event trigger");
        }
        String event = json.get("event").getAsString();
        String value = json.has("value") && !json.get("value").isJsonNull()
                ? json.get("value").getAsString() : null;
        return new TriggerInstance(event, value, player);
    }

    /** Exposes the vanilla predicate hook to the addon's central event helper. */
    @Override
    public void trigger(ServerPlayer player, Predicate<TriggerInstance> predicate) {
        super.trigger(player, predicate);
    }

    public static class TriggerInstance extends AbstractCriterionTriggerInstance {

        private final String event;

        @Nullable
        private final String value;

        public TriggerInstance(String event, @Nullable String value, ContextAwarePredicate player) {
            super(NarutoTriggers.ADDON_EVENT_ID, player);
            this.event = event;
            this.value = value;
        }

        public boolean matches(String event, @Nullable String value) {
            return this.event.equals(event) && (this.value == null || this.value.equals(value));
        }
    }
}
