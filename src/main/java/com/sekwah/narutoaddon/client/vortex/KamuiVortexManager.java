package com.sekwah.narutoaddon.client.vortex;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import com.sekwah.narutoaddon.network.s2c.KamuiVortexS2CPacket;

import java.util.ArrayList;
import java.util.List;

/**
 * Client-side registry of active Kamui vortex post-effects.
 *
 * <p>Thread-confined to the client thread: {@link #add} is invoked from the packet handler inside
 * {@code ctx.enqueueWork}, so no synchronisation is required.</p>
 *
 * <p>A swirl is keyed by its anchor: {@code self} for the caster's own screen, the entity id for a
 * body, a half-block-rounded point for a world position. That key is what lets a held swirl be
 * refreshed by keepalive packets without restarting its fade, and lets the release swirl take over
 * from the held one at exactly the same spot instead of stacking on top of it.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class KamuiVortexManager {

    public static final int TYPE_SELF_FULLSCREEN = 0;
    public static final int TYPE_ENTITY_ANCHORED = 1;
    public static final int TYPE_WORLD_POS = 2;

    /** Ticks a held swirl needs to fade in when it opens and out when it is left to expire. */
    private static final float HOLD_FADE_TICKS = 10.0f;
    /** Ticks a hold needs to reach full "dragging the body in" squeeze. */
    private static final float HOLD_GROW_TICKS = 30.0f;
    /**
     * How fast the vortex turns at full strength, in radians per second (2.0 ~ 115 deg/s). The angle
     * keeps accumulating for as long as the swirl lives, so a held swirl never freezes on screen and
     * every swirl slows down instead of stopping abruptly as its amplitude falls off.
     */
    private static final float SPIN_RADS_PER_SECOND = 2.0f;

    private static final List<Vortex> vortices = new ArrayList<>();
    private static Level lastLevel;

    private KamuiVortexManager() {
    }

    public static void add(int type, int entityId, double x, double y, double z, float yOffset,
                           float worldRadius, float maxStrength, int durationTicks, int phase) {
        if (durationTicks <= 0) {
            return;
        }
        // Capture the level this vortex belongs to, so a later level change can drop only the ones
        // that belonged to the previous level.
        Level level = Minecraft.getInstance().level;
        prune();
        String key = anchorKey(type, entityId, x, y, z);
        float carriedSpin = Float.NaN;
        if (phase == KamuiVortexS2CPacket.PHASE_HOLD) {
            for (Vortex v : vortices) {
                if (v.phase == KamuiVortexS2CPacket.PHASE_HOLD && key.equals(v.key)) {
                    // Keepalive: extend the running hold instead of restarting its fade and squeeze.
                    v.extend(durationTicks);
                    return;
                }
            }
        } else {
            // Anything else happening at this anchor supersedes a swirl that is still held open, and
            // inherits how far it had already turned: the release must not snap back to 0 radians.
            for (Vortex v : vortices) {
                if (v.phase == KamuiVortexS2CPacket.PHASE_HOLD && key.equals(v.key)) {
                    carriedSpin = v.spinAngle;
                }
            }
            vortices.removeIf(v -> v.phase == KamuiVortexS2CPacket.PHASE_HOLD && key.equals(v.key));
        }
        Vortex added = new Vortex(key, type, entityId, x, y, z, yOffset, worldRadius, maxStrength,
                durationTicks, phase, level);
        if (!Float.isNaN(carriedSpin)) {
            added.spinAngle = carriedSpin;
        }
        vortices.add(added);
    }

    private static String anchorKey(int type, int entityId, double x, double y, double z) {
        if (type == TYPE_SELF_FULLSCREEN) {
            return "self";
        }
        if (type == TYPE_ENTITY_ANCHORED) {
            return "e" + entityId;
        }
        return "w" + Math.round(x * 2.0d) + "," + Math.round(y * 2.0d) + "," + Math.round(z * 2.0d);
    }

    private static void prune() {
        for (int i = vortices.size() - 1; i >= 0; i--) {
            Vortex v = vortices.get(i);
            if (v.elapsedTicks >= v.durationTicks) {
                vortices.remove(i);
            }
        }
    }

    public static List<Vortex> active(float partialTick) {
        prune();
        return new ArrayList<>(vortices);
    }

    public static boolean hasActive() {
        return !vortices.isEmpty();
    }

    public static void clear() {
        vortices.clear();
    }

    /** 0..1 progress of an ABSORB vortex anchored to this entity, or -1 when there is none. */
    public static float absorbProgress(int entityId, float partialTick) {
        for (Vortex v : vortices) {
            if (v.entityId != entityId || v.phase != KamuiVortexS2CPacket.PHASE_ABSORB) {
                continue;
            }
            if (v.type != TYPE_SELF_FULLSCREEN && v.type != TYPE_ENTITY_ANCHORED) {
                continue;
            }
            return v.progress(partialTick);
        }
        return -1.0f;
    }

    /**
     * 0..1 how far a HELD swirl has dragged this entity in (saturating), or -1 when there is none.
     * Separated from {@link #absorbProgress} because a hold never completes: the body must stay
     * visibly in the world until the caster lets go.
     */
    public static float holdProgress(int entityId, float partialTick) {
        for (Vortex v : vortices) {
            if (v.entityId != entityId || !v.isHold()) {
                continue;
            }
            if (v.type != TYPE_SELF_FULLSCREEN && v.type != TYPE_ENTITY_ANCHORED) {
                continue;
            }
            return v.holdGrow(partialTick);
        }
        return -1.0f;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event == null || event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != lastLevel) {
            // A vortex is dropped only when the level it was created in is no longer the level being
            // rendered: an EMERGE that arrives in the same tick as the dimension change survives,
            // while the pre-teleport ABSORB of the old level is still dropped.
            lastLevel = mc.level;
            vortices.removeIf(v -> v.level != mc.level);
        }
        if (mc.level == null) {
            return;
        }
        for (int i = vortices.size() - 1; i >= 0; i--) {
            Vortex v = vortices.get(i);
            v.elapsedTicks += 1.0f;
            v.advanceSpin();
            if (v.elapsedTicks >= v.durationTicks) {
                vortices.remove(i);
            }
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    public static final class Vortex {
        /** Anchor identity: {@code self}, {@code e<id>} or a rounded world point. */
        public final String key;
        public final int type;
        public final int entityId;
        public final double x;
        public final double y;
        public final double z;
        public final float yOffset;
        public final float worldRadius;
        public final float maxStrength;
        public final int phase;
        public int durationTicks;
        public float elapsedTicks;
        /** Rotation accumulated over the lifetime of this swirl, in radians. */
        public float spinAngle;
        /** The client level that was current when this vortex was added. */
        public final Level level;

        public Vortex(String key, int type, int entityId, double x, double y, double z, float yOffset,
                      float worldRadius, float maxStrength, int durationTicks, int phase, Level level) {
            this.key = key;
            this.type = type;
            this.entityId = entityId;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yOffset = yOffset;
            this.worldRadius = worldRadius;
            this.maxStrength = maxStrength;
            this.durationTicks = durationTicks;
            this.phase = phase;
            this.elapsedTicks = 0.0f;
            this.spinAngle = 0.0f;
            this.level = level;
        }

        /** Pushes the expiry out for a keepalive without touching the elapsed time. */
        public void extend(int ticks) {
            this.durationTicks = Math.max(this.durationTicks, (int) this.elapsedTicks + ticks);
        }

        public boolean isHold() {
            return this.phase == KamuiVortexS2CPacket.PHASE_HOLD;
        }

        public boolean isEmerge() {
            return this.phase == KamuiVortexS2CPacket.PHASE_EMERGE;
        }

        public float progress(float partialTick) {
            float p = (elapsedTicks + partialTick) / (float) Math.max(1, durationTicks);
            return Math.max(0.0f, Math.min(1.0f, p));
        }

        /** How hard the swirl bites right now: 0 when it is not visible at all. */
        public float amplitude(float partialTick) {
            if (isHold()) {
                // Full strength for the whole hold, with a short fade so it never pops on or off.
                float elapsed = elapsedTicks + partialTick;
                float fadeIn = Mth.clamp(elapsed / HOLD_FADE_TICKS, 0.0f, 1.0f);
                float fadeOut = Mth.clamp((durationTicks - elapsed) / HOLD_FADE_TICKS, 0.0f, 1.0f);
                return fadeIn * fadeOut;
            }
            float p = progress(partialTick);
            float smooth = p * p * (3.0f - 2.0f * p);
            return isEmerge() ? 1.0f - smooth : smooth;
        }

        /** 0..1 how far a held body has been dragged in, saturating so it never fully vanishes. */
        public float holdGrow(float partialTick) {
            return Mth.clamp((elapsedTicks + partialTick) / HOLD_GROW_TICKS, 0.0f, 1.0f);
        }

        /** One client tick of rotation, tied to the amplitude so the spin eases in and out. */
        public void advanceSpin() {
            this.spinAngle += spinSpeed() / 20.0f;
        }

        /** Total rotation to hand to the shader, interpolated for the partial tick. */
        public float spinAngle(float partialTick) {
            return this.spinAngle + spinSpeed() * (partialTick / 20.0f);
        }

        private float spinSpeed() {
            return SPIN_RADS_PER_SECOND * amplitude(0.0f);
        }
    }
}
