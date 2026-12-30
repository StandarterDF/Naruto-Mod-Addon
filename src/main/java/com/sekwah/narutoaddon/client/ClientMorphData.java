package com.sekwah.narutoaddon.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The client half of a mind transfer: which players are currently wearing a mob's body, and which.
 *
 * <p>The server broadcasts this to everyone who can see the morphed player, so the appearance is
 * not a private illusion: another player sees a zombie walk up to them, not a player in a zombie
 * costume. The entries are keyed by entity id because that is what the renderer has in hand.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ClientMorphData {

    private record Morph(String type, String name, float maxHealth) {
    }

    private static final Map<Integer, Morph> MORPHS = new HashMap<>();
    private static final UUID MORPH_HEALTH = UUID.fromString("9f4a1c00-0101-4a00-8000-000000000101");

    /** Remaining ticks from the last server update; counted down locally in between. */
    private static int remainingTicks;
    private static int totalTicks;

    /** When the last timer packet arrived, and how long the start hint stays up. */
    private static long lastTimerTick;
    private static long hintUntil;

    /** Entity ids belong to one level; entries from the level just left would point at strangers. */
    private static ResourceLocation dimension;

    private ClientMorphData() {
    }

    /** Called from the packet handler; an empty type means the mind went home. */
    public static void set(int entityId, String type, String name, float maxHealth) {
        Minecraft minecraft = Minecraft.getInstance();
        boolean local = minecraft.player != null && minecraft.player.getId() == entityId;
        if (dimension == null && minecraft.level != null) {
            dimension = minecraft.level.dimension().location();
        }
        if (type == null || type.isEmpty()) {
            MORPHS.remove(entityId);
            if (local) {
                remainingTicks = 0;
                totalTicks = 0;
                lastTimerTick = 0;
                hintUntil = 0;
            }
        } else {
            MORPHS.put(entityId, new Morph(type, name == null ? "" : name, maxHealth));
            if (local) {
                hintUntil = minecraft.level == null ? 0L : minecraft.level.getGameTime() + 120L;
            }
        }
    }

    /** The server's clock, a few times a second. */
    public static void setTimer(int remaining, int total) {
        remainingTicks = Math.max(0, remaining);
        totalTicks = Math.max(1, total);
        Minecraft minecraft = Minecraft.getInstance();
        lastTimerTick = minecraft.level == null ? 0L : minecraft.level.getGameTime();
    }

    /** @return whether the two-line "what you are / what the button does" hint is still due. */
    public static boolean isHintVisible() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null && minecraft.player != null
                && has(minecraft.player.getId()) && minecraft.level.getGameTime() < hintUntil;
    }

    public static int remainingTicks() {
        return remainingTicks;
    }

    public static int totalTicks() {
        return totalTicks;
    }

    public static boolean has(int entityId) {
        return MORPHS.containsKey(entityId);
    }

    public static String type(int entityId) {
        Morph morph = MORPHS.get(entityId);
        return morph == null ? "" : morph.type();
    }

    public static String name(int entityId) {
        Morph morph = MORPHS.get(entityId);
        return morph == null ? "" : morph.name();
    }

    /** The body's maximum health, so the local HUD shows the right number of hearts. */
    public static float maxHealth(int entityId) {
        Morph morph = MORPHS.get(entityId);
        return morph == null ? 0.0f : morph.maxHealth();
    }

    /**
     * How much the player's body is scaled to match the worn mob, as a multiple of a normal player.
     * The hitbox and eye height do not read this: the server sends the exact combined scale in the
     * size packet, which also knows about a size technique on top of the body. This is kept for
     * questions about the worn form itself.
     */
    public static float scale(int entityId) {
        String type = type(entityId);
        if (type.isEmpty()) {
            return 1.0f;
        }
        return EntityType.byString(type)
                .map(entityType -> Mth.clamp(entityType.getDimensions().height / 1.8f, 0.4f, 4.0f))
                .orElse(1.0f);
    }

    /** Drops the whole view: every worn body, the local timer and the start hint. */
    private static void clearAll() {
        MORPHS.clear();
        remainingTicks = 0;
        totalTicks = 0;
        lastTimerTick = 0;
        hintUntil = 0;
    }

    /**
     * A trip to another level replaces every entity id, so the morph view of the old one is
     * dropped before the new packets land. A respawn in the same dimension keeps its ids (and the
     * view stays valid). Leaving the world clears everything.
     */
    @SubscribeEvent
    public static void onPlayerClone(ClientPlayerNetworkEvent.Clone event) {
        LocalPlayer player = event.getNewPlayer();
        if (player == null) {
            return;
        }
        ResourceLocation next = player.level().dimension().location();
        if (dimension != null && !dimension.equals(next)) {
            clearAll();
        }
        dimension = next;
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clearAll();
        dimension = null;
    }

    /** A new level means new entity ids; old entries would point at strangers. */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            clearAll();
            dimension = null;
            return;
        }
        long now = minecraft.level.getGameTime();
        if (!has(minecraft.player.getId())) {
            remainingTicks = 0;
            totalTicks = 0;
            lastTimerTick = 0;
        } else {
            if (remainingTicks > 0 && !minecraft.isPaused()) {
                // The pause screen freezes the server too; counting down through it would eat the hold.
                remainingTicks--;
            }
            // Safety net: if the clear packet is ever lost, the missing clock eventually takes the
            // worn form off anyway, so the hitbox and eye height cannot stay stretched.
            if (totalTicks > 0 && lastTimerTick > 0 && !minecraft.isPaused()
                    && now - lastTimerTick > 100L) {
                MORPHS.remove(minecraft.player.getId());
                remainingTicks = 0;
                totalTicks = 0;
                lastTimerTick = 0;
                hintUntil = 0;
            }
        }
        // The server changes the player's real maximum health, but attributes are not synced;
        // without this the HUD would draw a pig's five hearts on a twenty-heart bar. Only touch the
        // modifier when the wanted maximum actually changes: removing and re-adding it every tick
        // makes vanilla clamp the current health to the modifier-free maximum.
        AttributeInstance health = minecraft.player.getAttribute(Attributes.MAX_HEALTH);
        if (health == null) {
            return;
        }
        AttributeModifier existing = health.getModifier(MORPH_HEALTH);
        float wanted = maxHealth(minecraft.player.getId());
        if (wanted <= 0.0f) {
            if (existing != null) {
                health.removeModifier(MORPH_HEALTH);
            }
            return;
        }
        double addition = 0.0d;
        double multiplyBase = 1.0d;
        double multiplyTotal = 1.0d;
        for (AttributeModifier modifier : health.getModifiers()) {
            if (modifier.getId().equals(MORPH_HEALTH)) {
                continue;
            }
            switch (modifier.getOperation()) {
                case ADDITION -> addition += modifier.getAmount();
                case MULTIPLY_BASE -> multiplyBase += modifier.getAmount();
                case MULTIPLY_TOTAL -> multiplyTotal += modifier.getAmount();
                default -> {
                }
            }
        }
        double without = (health.getBaseValue() + addition) * multiplyBase * multiplyTotal;
        double difference = wanted - without;
        if (existing != null && Math.abs(existing.getAmount() - difference) < 1.0E-6) {
            return;
        }
        if (existing != null) {
            health.removeModifier(MORPH_HEALTH);
        }
        if (Math.abs(difference) > 1.0E-6) {
            health.addTransientModifier(new AttributeModifier(
                    MORPH_HEALTH, "mind_morph_health", difference,
                    AttributeModifier.Operation.ADDITION));
        }
    }
}
