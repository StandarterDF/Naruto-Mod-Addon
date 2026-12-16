package com.sekwah.narutoaddon.client.keybinds;

import com.sekwah.narutoaddon.NarutoAddonMod;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * The addon's own keybinds.
 *
 * <p>The base 1.8.1 owns the three jutsu keys, the leap and the menu, so this class only adds what
 * the addon needs on top. The first such key is the chakra thread: it used to be the held arm of the
 * chakra-adhesion combo, which meant a caster could not climb with adhesion and throw the thread in
 * the same press. A dedicated key leaves the two-key combo to the stance and gives the thread a
 * clean press-to-start, release-to-stop bind. It is rebindable like any other key.</p>
 */
@Mod.EventBusSubscriber(modid = NarutoAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AddonKeyMappings {

    /** Press starts the thread, release lets it go. */
    public static final KeyMapping CHAKRA_THREAD = new KeyMapping(
            "key.narutoaddon.chakra_thread", GLFW.GLFW_KEY_R, "narutomod.keys.category");

    private AddonKeyMappings() {
    }

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) {
        event.register(CHAKRA_THREAD);
    }
}
