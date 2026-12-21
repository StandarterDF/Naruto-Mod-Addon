package com.sekwah.narutoaddon.client.events;

import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.client.ClientGenjutsu;
import com.sekwah.narutoaddon.client.ClientImpureSummons;
import com.sekwah.narutoaddon.client.ClientPhasing;
import com.sekwah.narutoaddon.item.interfaces.IShouldHideNameplate;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class RenderEvents {

    /**
     * {@link net.minecraftforge.client.event.RenderPlayerEvent}
     *
     * @param event
     */
    @SubscribeEvent
    public static void playerRenderEvent(RenderPlayerEvent.Pre event) {
        event.getEntity().getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(ninjaData -> {
            if(ninjaData.getInvisible()) {
                event.setCanceled(true);
            }
        });
        //event.setCanceled(true);
    }

    @SubscribeEvent
    public static void renderNameplateEvent(RenderNameTagEvent event) {
        if (event.getResult() == Event.Result.DENY) {
            return;
        }
        Entity entity = event.getEntity();
        if (entity instanceof Mob mob) {
            // The caster's countdown over a genjutsu victim. Only the caster's client has an entry
            // (network/GenjutsuBroadcast), so everybody else keeps seeing no tag at all.
            int ticks = ClientGenjutsu.remainingTicks(mob.getId());
            if (ticks > 0) {
                event.setContent(ClientGenjutsu.countdownName(mob.getDisplayName(), ticks));
                // A victim usually has no custom name, so vanilla's shouldShowName() would drop the
                // tag; ALLOW forces the content above onto the screen.
                event.setResult(Event.Result.ALLOW);
            } else if (ClientImpureSummons.isSummon(mob.getId())) {
                // The owner's impure summons carry an endless timer in the same name-tag shape.
                event.setContent(ClientImpureSummons.infinityName(mob.getDisplayName()));
                event.setResult(Event.Result.ALLOW);
            }
            return;
        }
        if (entity instanceof Player player) {
            // A body that is half in the other dimension does not advertise itself: the ghost
            // shell would otherwise float under a solid name tag. Hiding the disguise name tag
            // below is a separate feature.
            if (ClientPhasing.isPhasing(player.getId())) {
                event.setResult(Event.Result.DENY);
                return;
            }
            ItemStack itemStack = player.getItemBySlot(EquipmentSlot.HEAD);
            Item item = itemStack.getItem();
            // Two interfaces answer the same question: the addon's own copy, used by the pieces it
            // registers (headbands), and the base mod's, implemented by the armour it registers
            // (the ANBU masks among them). Checking only ours left every base mask showing the
            // wearer's name.
            boolean hideNameplate = item instanceof IShouldHideNameplate own && own.shouldHideNameplate(entity);
            if (!hideNameplate
                    && item instanceof com.sekwah.narutomod.item.interfaces.IShouldHideNameplate base
                    && base.shouldHideNameplate(entity)) {
                hideNameplate = true;
            }
            if (hideNameplate) {
                event.setResult(Event.Result.DENY);
            }
        }
    }

}
