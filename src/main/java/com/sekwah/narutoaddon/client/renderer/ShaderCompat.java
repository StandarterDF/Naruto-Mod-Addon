package com.sekwah.narutoaddon.client.renderer;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.lang.reflect.Method;

/**
 * Answers one question the aura shell cannot answer on its own: is a shader pack drawing this frame?
 *
 * <p>Auras look right in vanilla because they are three passes of ordinary entity geometry: a
 * translucent emissive base, an additive energy-swirl plasma and an additive halo. Shader packs
 * replace the entity pipeline and commonly mishandle the energy-swirl core shader and additive
 * blending on entity layers - the shell then shimmers, blinks or fades in and out as the camera and
 * the player move. The pack also renders every entity layer a second time for its shadow map, where
 * a translucent aura has no business being.</p>
 *
 * <p>Iris and Oculus expose the answer through {@code IrisApi}; OptiFine through
 * {@code Config.isShaders()}. Both are optional, so the lookups are reflective and cached: the
 * renderer keeps working with no shader mod installed and without a compile-time dependency on
 * either.</p>
 */
public final class ShaderCompat {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static boolean resolved;
    private static Object irisApi;
    private static Method irisInUse;
    private static Method irisShadowPass;
    private static Method optifineIsShaders;

    /** Last answer, so a pack being switched on or off is named in the log exactly once. */
    private static Boolean lastActive;

    private ShaderCompat() {
    }

    /** @return whether a shader pack is currently rendering the world. */
    public static boolean shadersActive() {
        resolve();
        boolean active = false;
        if (irisApi != null) {
            try {
                active = Boolean.TRUE.equals(irisInUse.invoke(irisApi));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                irisApi = null;
            }
        }
        if (!active && optifineIsShaders != null) {
            try {
                active = Boolean.TRUE.equals(optifineIsShaders.invoke(null));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                optifineIsShaders = null;
            }
        }
        if (lastActive == null || lastActive != active) {
            lastActive = active;
            LOGGER.info("Mode auras: {} path ({})", active ? "shader-safe" : "full",
                    active ? "shader pack in use" : "no shader pack");
        }
        return active;
    }

    /**
     * @return whether Iris is drawing its shadow map right now. The aura returns early during that
     *     pass: a shell made of translucent light should not cast a body-shaped shadow, and letting
     *     it does make the real-time shadow flicker on some packs.
     */
    public static boolean renderingShadowPass() {
        resolve();
        if (irisApi == null || irisShadowPass == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(irisShadowPass.invoke(irisApi));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            irisShadowPass = null;
            return false;
        }
    }

    /** Finds the optional shader APIs once; a miss stays a miss. */
    private static void resolve() {
        if (resolved) {
            return;
        }
        resolved = true;
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Method getInstance = api.getMethod("getInstance");
            irisApi = getInstance.invoke(null);
            irisInUse = api.getMethod("isShaderPackInUse");
            irisShadowPass = api.getMethod("isRenderingShadowPass");
            return;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            irisApi = null;
            irisInUse = null;
            irisShadowPass = null;
        }
        try {
            Class<?> config = Class.forName("net.optifine.Config");
            optifineIsShaders = config.getMethod("isShaders");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            optifineIsShaders = null;
        }
    }
}
