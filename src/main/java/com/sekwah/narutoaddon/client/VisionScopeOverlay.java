package com.sekwah.narutoaddon.client;

/**
 * The vanilla spyglass vignette is intentionally preserved for every eye and world-vision effect.
 *
 * <p>Eye markers drawn in the GUI pass render over the scope through their own overlay handlers,
 * which run after the vanilla {@code SPYGLASS} overlay. World-space markers stay in the level pass
 * and therefore remain behind the GUI scope; this is intentional.</p>
 */
public final class VisionScopeOverlay {

    private VisionScopeOverlay() {
    }
}
