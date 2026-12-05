package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.NarutoAddonMod;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.capabilities.skills.SkillData;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.network.AddonDataSync;
import com.sekwah.narutoaddon.skills.SkillTree;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * Brings saves written before the clone variants were removed back into a sane state.
 *
 * <p>The variant techniques (water, mud, clay, decoy, medic, chibi and the clone swap) are gone from
 * the registry, but the entities and player data they left behind still reference them. Nothing here
 * rewrites content: an old variant clone simply keeps living as an ordinary shadow clone with its
 * legacy tags stripped, and orphaned skill/mastery/disable entries are dropped without refunding the
 * points that were spent on them (the owner chose that).</p>
 *
 * <p>Server side only: the client has no authority over this state and would only fight the server
 * over it.</p>
 */
@Mod.EventBusSubscriber(modid = NarutoAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CloneLegacyCompat {

    /**
     * Persistent-data keys stamped on clones of the removed variants. Everything else (owner, chibi,
     * meditating, worker and so on) is legitimate state and must survive.
     */
    private static final List<String> LEGACY_CLONE_TAGS = List.of(
            // Water clone
            "narutomod:water_clone",
            "narutomod:water_until",
            "narutomod:water_owner",
            // Mud clone
            "narutomod:mud_clone",
            "narutomod:mud_until",
            "narutomod:mud_anchor_x",
            "narutomod:mud_anchor_y",
            "narutomod:mud_anchor_z",
            // Clay clone
            "narutomod:clay_clone",
            "narutomod:clay_until",
            // Decoy clone
            "narutomod:decoy_clone",
            "narutomod:decoy_until",
            // Medic clone
            "narutomod:medic_clone",
            "narutomod:medic_until",
            "narutomod:medic_healed"
    );

    /** The removed techniques, by path; both namespaces are cleaned because old saves used either. */
    private static final List<String> REMOVED_ABILITY_PATHS = List.of(
            "chibi_shadow_clone",
            "clone_swap",
            "water_clone",
            "mud_clone",
            "clay_clone",
            "clone_decoy",
            "clone_medic"
    );

    private CloneLegacyCompat() {
    }

    /** Strips the removed-variant tags as soon as an old clone joins the world; the clone itself stays. */
    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        if (!(event.getEntity() instanceof ShadowCloneEntity clone)) {
            return;
        }
        CompoundTag data = clone.getPersistentData();
        for (String tag : LEGACY_CLONE_TAGS) {
            data.remove(tag);
        }
    }

    /** Drops the saved state of the removed techniques once the player is fully in the world. */
    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        player.getCapability(NinjaCapabilityHandler.NINJA_DATA).ifPresent(data -> {
            if (migrate(data)) {
                AddonDataSync.send(player);
            }
        });
    }

    /**
     * @return true when something changed, so the caller can push a fresh snapshot to the client.
     */
    private static boolean migrate(INinjaData data) {
        boolean changed = false;

        // Nodes that no longer exist are just forgotten. Points are deliberately not refunded: the
        // owner's call, and a refund would let a save bank points it never paid for.
        SkillData skills = data.getSkillData();
        changed |= skills.getUnlocked().removeIf(id -> id != null && !SkillTree.hasPath(id.getPath()));

        for (String path : REMOVED_ABILITY_PATHS) {
            for (ResourceLocation id : ids(path)) {
                if (data.getMasteryData().getCasts(id) != 0
                        || data.getMasteryData().getCredit(id) != 0f) {
                    changed = true;
                }
                data.getMasteryData().reset(id);
                changed |= data.getToggleAbilityData().removeAbility(id);
                if (data.getDisabledAbilityData().contains(id)) {
                    data.getDisabledAbilityData().setDisabled(id, false);
                    changed = true;
                }
            }
        }
        return changed;
    }

    /** Both spellings a save may hold for one technique path. */
    private static List<ResourceLocation> ids(String path) {
        return List.of(
                new ResourceLocation("narutoaddon", path),
                new ResourceLocation("narutomod", path)
        );
    }
}
