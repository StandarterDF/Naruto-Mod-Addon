package com.sekwah.narutoaddon.compat;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.util.Set;

/**
 * Epic Fight integration, without compiling against Epic Fight.
 *
 * <p>Epic Fight 20.14 decides whether the player fights in its own mode or in vanilla mode by
 * looking the held item up in two client-side sets: {@code combatPreferredItems} and
 * {@code miningPreferredItems}. Those sets are filled from {@code epicfight-client.toml} on
 * startup; the list is only generated automatically when both lists are empty. On an existing
 * profile (where another mod already populated the list) a newly installed addon never enters it,
 * so its swords stay in the vanilla (MINING) mode and are treated as plain Minecraft weapons.</p>
 *
 * <p>The weapon capabilities themselves are data-driven ({@code data/<ns>/capabilities/weapons/})
 * and load fine; only the preference list is stale. This helper adds the addon's Epic Fight
 * weapons to the live set on every startup and config reload, so the mode switches to Epic Fight
 * as soon as one of them is held. Missing or renamed Epic Fight internals are ignored and never
 * break the addon.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.MOD,
        value = net.minecraftforge.api.distmarker.Dist.CLIENT)
public final class EpicFightCompat {

    private static final String EPICFIGHT_MOD_ID = "epicfight";
    private static final String CLIENT_CONFIG_CLASS = "yesman.epicfight.config.ClientConfig";
    private static final String COMBAT_FIELD = "combatPreferredItems";
    private static final String MINING_FIELD = "miningPreferredItems";
    private static final String COMPUTE_SHADER_FIELD = "activateComputeShader";

    /**
     * Every item that has a weapon capability JSON under {@code data/<ns>/capabilities/weapons/}.
     * Kept by registry id so no Epic Fight or addon-only class has to be loaded here.
     */
    private static final String[] WEAPON_IDS = {
            "narutoaddon:bone_blade",
            "narutoaddon:halo_hurricane_shuriken",
            "narutoaddon:hidan_scythe",
            "narutoaddon:hiramekarei",
            "narutoaddon:kabutowari",
            "narutoaddon:kiba",
            "narutoaddon:kubikiribocho",
            "narutoaddon:nuibari",
            "narutoaddon:samehada",
            "narutoaddon:shibuki",
            "narutomod:katana"
    };

    private static boolean loggedSuccess;
    private static boolean loggedFailure;

    /** Cached Epic Fight compute-shader switch; looked up lazily and dropped if it stops working. */
    private static Field computeShaderField;
    private static boolean computeShaderResolved;

    private EpicFightCompat() {
    }

    /** @return whether Epic Fight is present in this instance. */
    public static boolean isLoaded() {
        return ModList.get().isLoaded(EPICFIGHT_MOD_ID);
    }

    /**
     * Turns off Epic Fight's compute-shader mesh path for the duration of one of our entity-renderer
     * captures and returns the state that was in effect.
     *
     * <p>Epic Fight renders patched entities (the player among them) from its own
     * {@code RenderLivingEvent.Pre} handler. With {@code use_compute_shader} enabled its
     * {@code SkinnedMesh#draw} does not write vertices into the {@code MultiBufferSource} it is
     * handed: it runs a compute pass and issues {@code glDrawArrays} directly with the current
     * pose stack and {@code RenderSystem} model-view state. A capture calls the entity renderer
     * outside the normal entity pass with a camera-relative pose stack that deliberately carries
     * no view rotation (our silhouette shader applies it through a uniform), and with the
     * model-view pinned to identity - so those direct draws paint the creature at a fixed screen
     * spot that follows the camera. With the flag off, Epic Fight takes its CPU path and writes the
     * same mesh into the capture sink; the shell then draws it normally.</p>
     *
     * @return whether the path was on and has been disabled; pass it to
     *         {@link #restoreComputeShader(boolean)} in a {@code finally} block.
     */
    public static boolean suspendComputeShader() {
        Field field = computeShaderField();
        if (field == null) {
            return false;
        }
        try {
            boolean previous = field.getBoolean(null);
            if (previous) {
                field.setBoolean(null, false);
            }
            return previous;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            computeShaderField = null;
            return false;
        }
    }

    /** Puts back the compute-shader switch state returned by {@link #suspendComputeShader()}. */
    public static void restoreComputeShader(boolean previous) {
        if (!previous) {
            return;
        }
        Field field = computeShaderField;
        if (field == null) {
            return;
        }
        try {
            field.setBoolean(null, true);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            computeShaderField = null;
        }
    }

    private static Field computeShaderField() {
        if (!computeShaderResolved) {
            computeShaderResolved = true;
            if (isLoaded()) {
                try {
                    computeShaderField = Class.forName(CLIENT_CONFIG_CLASS).getField(COMPUTE_SHADER_FIELD);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                    computeShaderField = null;
                }
            }
        }
        return computeShaderField;
    }

    /**
     * Adds the addon's weapons to Epic Fight's combat-preferred set and removes them from the
     * mining-preferred one. Safe to call repeatedly; does nothing when Epic Fight is absent.
     */
    public static void applyCombatPreferences() {
        if (!isLoaded() || !FMLEnvironment.dist.isClient()) {
            return;
        }
        try {
            Class<?> configClass = Class.forName(CLIENT_CONFIG_CLASS);
            Field combatField = configClass.getField(COMBAT_FIELD);
            Field miningField = configClass.getField(MINING_FIELD);
            Object combatValue = combatField.get(null);
            Object miningValue = miningField.get(null);
            if (!(combatValue instanceof Set<?>) || !(miningValue instanceof Set<?>)) {
                // Epic Fight has not loaded its client config yet; a later event will retry.
                return;
            }

            @SuppressWarnings("unchecked")
            Set<Item> combatItems = (Set<Item>) combatValue;
            @SuppressWarnings("unchecked")
            Set<Item> miningItems = (Set<Item>) miningValue;

            int changed = 0;
            for (String id : WEAPON_IDS) {
                Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(id));
                if (item == null) {
                    continue;
                }
                if (combatItems.add(item)) {
                    changed++;
                }
                if (miningItems.remove(item)) {
                    changed++;
                }
            }

            if (!loggedSuccess) {
                loggedSuccess = true;
                LoggerFactory.getLogger("narutoaddon").info(
                        "Epic Fight compatibility: {} addon weapons marked as combat-preferred ({} new entries)",
                        WEAPON_IDS.length, changed);
            }
        } catch (ReflectiveOperationException | LinkageError | UnsupportedOperationException e) {
            if (!loggedFailure) {
                loggedFailure = true;
                LoggerFactory.getLogger("narutoaddon").warn(
                        "Epic Fight compatibility: could not update the weapons preference list: {}",
                        e.toString());
            }
        }
    }

    /**
     * Epic Fight rebuilds its preference sets when its client config is (re)loaded. Running on
     * LOWEST priority makes this callback land after Epic Fight's own config handler.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onModConfig(ModConfigEvent event) {
        if (EPICFIGHT_MOD_ID.equals(event.getConfig().getModId())) {
            applyCombatPreferences();
        }
    }
}
