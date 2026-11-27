package com.sekwah.narutoaddon.events;

import com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import com.sekwah.narutoaddon.network.PacketHandler;
import com.sekwah.narutoaddon.network.s2c.ClientboundThreatDropsPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

/**
 * Server-side Senrigan threat readout: reads each nearby mob's fate - the exact loot its table will
 * give this caster - and ships it to every caster that has the eye open.
 *
 * <p>This is a promise, not a guess. The roll is made once, seeded from the body's own UUID, and the
 * very same stacks are used as the drops when that caster kills the body. The card above a mob can
 * therefore be read literally: what is shown is what will fall, and nothing else.</p>
 *
 * <p>The roll is taken raw ({@code LootTable#getRandomItemsRaw}) for two reasons: a preview that ran
 * global loot modifiers could hand items out through a modifier's side effect, and the pack's
 * modifiers are keyed to real kills, so including them would make the card disagree with the fate it
 * is meant to show.</p>
 */
@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SenriganThreatEvents {

    /** How far around the caster the far eye reads a body's fate. */
    private static final double RANGE = 32.0d;

    /** How long a read fate stays binding, in ticks (five minutes). */
    private static final long FATE_TICKS = 20L * 60L * 5L;

    /** Ceiling on remembered fates, so a long session in a mob farm cannot grow the map forever. */
    private static final int MAX_FATES = 2048;

    /**
     * Read fates, keyed by the body's UUID. A fate outlives the scan that made it: the card said what
     * would drop, so the drop has to keep that promise even after the body walks out of range. The
     * level is part of the fate: unloading Kamui or Dharma must not touch a promise made in the
     * Overworld.
     */
    private static final Map<UUID, Fate> FATE = new LinkedHashMap<>(256, 0.75f, false) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, Fate> eldest) {
            return size() > MAX_FATES;
        }
    };

    /**
     * Last fate sent to each player, keyed by player uuid, then level, then entity id, so a card is
     * sent once per level. Entity ids restart in every level, so the level cannot be left out.
     */
    private static final Map<UUID, Map<ResourceKey<Level>, Map<Integer, List<ItemStack>>>> LAST_SENT =
            new HashMap<>();

    /** Tick counter used to throttle the scan to once every 20 ticks. */
    private static int tickCounter = 0;

    private SenriganThreatEvents() {
    }

    /** One body's fate: the stacks that will fall, the level it was read in, and the caster. */
    private record Fate(UUID caster, ResourceKey<Level> level, long until, List<ItemStack> items) {
    }

    /** What one caster's scan covered this tick: its level and the entity ids still in range. */
    private record SeenLevel(ResourceKey<Level> level, Set<Integer> ids) {
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (++tickCounter % 20 != 0) {
            return;
        }

        Map<UUID, SeenLevel> seenByPlayer = new HashMap<>();

        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).resolve().orElse(null);
            if (ninjaData == null || !SenriganAbility.isActive(ninjaData)) {
                continue;
            }
            ServerLevel level = player.serverLevel();
            List<LivingEntity> entities = level.getEntitiesOfClass(LivingEntity.class,
                    player.getBoundingBox().inflate(RANGE),
                    entity -> entity != player && entity.isAlive());

            Set<Integer> playerSeen = new HashSet<>();
            seenByPlayer.put(player.getUUID(), new SeenLevel(level.dimension(), playerSeen));
            Map<Integer, List<ItemStack>> lastForPlayer = lastSentFor(player, level);

            for (LivingEntity entity : entities) {
                playerSeen.add(entity.getId());
                List<ItemStack> fate = fateOf(level, entity, player);
                List<ItemStack> last = lastForPlayer.get(entity.getId());
                if (fate == null || fate.isEmpty()) {
                    // No card belongs to this caster any more. Withdraw one that was already shown
                    // instead of leaving it hanging over a body whose fate is gone.
                    if (last != null) {
                        lastForPlayer.remove(entity.getId());
                        sendCard(player, entity.getId(), List.of());
                    }
                    continue;
                }
                if (last == null || !listsEqual(last, fate)) {
                    lastForPlayer.put(entity.getId(), copyList(fate));
                    sendCard(player, entity.getId(), fate);
                }
            }
        }

        // Trim per-player bookkeeping to entities still in range, and tell the client to drop the
        // cards of everything that left. A closed eye means every card that player was shown is
        // stale, so the whole set is withdrawn and the entry itself is forgotten.
        Iterator<Map.Entry<UUID, Map<ResourceKey<Level>, Map<Integer, List<ItemStack>>>>> players =
                LAST_SENT.entrySet().iterator();
        while (players.hasNext()) {
            Map.Entry<UUID, Map<ResourceKey<Level>, Map<Integer, List<ItemStack>>>> entry = players.next();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                // Logged out; the client drops its own cache on LoggingOut.
                players.remove();
                continue;
            }
            SeenLevel seen = seenByPlayer.get(entry.getKey());
            if (seen == null) {
                withdrawAll(player, entry.getValue());
                players.remove();
                continue;
            }
            Iterator<Map.Entry<ResourceKey<Level>, Map<Integer, List<ItemStack>>>> levels =
                    entry.getValue().entrySet().iterator();
            while (levels.hasNext()) {
                Map.Entry<ResourceKey<Level>, Map<Integer, List<ItemStack>>> levelEntry = levels.next();
                Map<Integer, List<ItemStack>> cards = levelEntry.getValue();
                if (!levelEntry.getKey().equals(seen.level())) {
                    // Cards from another level cannot be drawn or matched here; entity ids would
                    // collide with this level's ids, so they are withdrawn rather than carried over.
                    withdrawLevel(player, cards);
                    levels.remove();
                    continue;
                }
                List<Integer> gone = new ArrayList<>();
                for (Integer id : cards.keySet()) {
                    if (!seen.ids().contains(id)) {
                        gone.add(id);
                    }
                }
                for (Integer id : gone) {
                    cards.remove(id);
                    sendCard(player, id, List.of());
                }
                if (cards.isEmpty()) {
                    levels.remove();
                }
            }
            if (entry.getValue().isEmpty()) {
                players.remove();
            }
        }
    }

    /** The level-scoped card cache for one caster, created on demand. */
    private static Map<Integer, List<ItemStack>> lastSentFor(ServerPlayer player, ServerLevel level) {
        return LAST_SENT.computeIfAbsent(player.getUUID(), key -> new HashMap<>())
                .computeIfAbsent(level.dimension(), key -> new HashMap<>());
    }

    /** Withdraws every card in one level bucket. */
    private static void withdrawLevel(ServerPlayer player, Map<Integer, List<ItemStack>> cards) {
        for (Integer id : cards.keySet()) {
            sendCard(player, id, List.of());
        }
    }

    /** Withdraws every card a player was shown, across all levels. */
    private static void withdrawAll(ServerPlayer player,
                                    Map<ResourceKey<Level>, Map<Integer, List<ItemStack>>> byLevel) {
        for (Map<Integer, List<ItemStack>> cards : byLevel.values()) {
            withdrawLevel(player, cards);
        }
    }

    /** Immediately withdraws every card when the eye closes, without waiting for the next scan. */
    public static void clearFor(ServerPlayer player) {
        Map<ResourceKey<Level>, Map<Integer, List<ItemStack>>> byLevel = LAST_SENT.remove(player.getUUID());
        if (byLevel != null) {
            withdrawAll(player, byLevel);
        }
    }

    /** Sends one card, or an empty stack list to withdraw it. */
    private static void sendCard(ServerPlayer player, int entityId, List<ItemStack> stacks) {
        PacketHandler.NARUTO_CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new ClientboundThreatDropsPacket(entityId, stacks));
    }

    /** Cards are per-body and per-connection: none of them survive a logout. */
    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        UUID id = player.getUUID();
        LAST_SENT.remove(id);
        FATE.values().removeIf(fate -> fate.caster().equals(id));
    }

    /** The body is recreated on respawn: forget what it was sent so the next scan sends it again. */
    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            LAST_SENT.remove(player.getUUID());
        }
    }

    /** Entity ids restart in a new level; forget the cards sent there so they are sent again. */
    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            LAST_SENT.remove(player.getUUID());
        }
    }

    /** Forget only the level that unloaded: Kamui/Dharma must not wipe cards read in the Overworld. */
    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        ResourceKey<Level> key = level.dimension();
        var server = level.getServer();
        Iterator<Map.Entry<UUID, Map<ResourceKey<Level>, Map<Integer, List<ItemStack>>>>> players =
                LAST_SENT.entrySet().iterator();
        while (players.hasNext()) {
            Map.Entry<UUID, Map<ResourceKey<Level>, Map<Integer, List<ItemStack>>>> entry = players.next();
            Map<Integer, List<ItemStack>> cards = entry.getValue().remove(key);
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player != null && cards != null) {
                withdrawLevel(player, cards);
            }
            if (player == null || entry.getValue().isEmpty()) {
                players.remove();
            }
        }
        FATE.values().removeIf(fate -> fate.level().equals(key));
    }

    /**
     * A stopped server owns nothing any more. Without this the static caches would survive going
     * back to the main menu and hold stacks and entity uuids from the world that was just unloaded.
     * Nobody is left to receive cards here, so the caches are dropped silently.
     */
    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        FATE.clear();
        LAST_SENT.clear();
        tickCounter = 0;
    }

    /** @return the fate to show for this body, reading it on first sight, or null when it has none. */
    private static List<ItemStack> fateOf(ServerLevel level, LivingEntity entity, ServerPlayer player) {
        long now = level.getGameTime();
        ResourceKey<Level> levelKey = level.dimension();
        Fate fate = FATE.get(entity.getUUID());
        if (fate != null) {
            if (!fate.level().equals(levelKey)) {
                // The uuid is being read in another level; that level's promise does not apply here.
                FATE.remove(entity.getUUID());
            } else if (fate.until() < now) {
                FATE.remove(entity.getUUID());
            } else if (fate.caster().equals(player.getUUID())) {
                return fate.items();
            } else {
                // Another caster read this body's fate first; the card belongs to them.
                return null;
            }
        }
        List<ItemStack> rolled = roll(level, entity, player);
        if (rolled.isEmpty()) {
            // Nothing to promise: no card and no override, so the body keeps its ordinary drop.
            return List.of();
        }
        FATE.put(entity.getUUID(), new Fate(player.getUUID(), levelKey, now + FATE_TICKS, rolled));
        return rolled;
    }

    /** Rolls this body's loot table once, seeded from the body itself, so the fate is stable. */
    private static List<ItemStack> roll(ServerLevel level, LivingEntity entity, ServerPlayer caster) {
        ResourceLocation tableId = entity.getLootTable();
        if (tableId == null) {
            return List.of();
        }
        LootTable table = level.getServer().getLootData().getLootTable(tableId);
        if (table == null) {
            return List.of();
        }

        LootParams params = new LootParams.Builder(level)
                .withParameter(LootContextParams.THIS_ENTITY, entity)
                .withParameter(LootContextParams.ORIGIN, entity.position())
                // The caster is passed as the killer so looting is part of the fate: the eye's own
                // Luck's Gaze adds its three levels through LootingLevelEvent, exactly as it would
                // on the real kill. No global loot modifier is run, so nothing can be handed out
                // here - the stacks are only remembered.
                .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().playerAttack(caster))
                .withOptionalParameter(LootContextParams.KILLER_ENTITY, caster)
                .withOptionalParameter(LootContextParams.LAST_DAMAGE_PLAYER, caster)
                .withLuck(0.0F)
                .create(LootContextParamSets.ENTITY);

        long seed = entity.getUUID().getMostSignificantBits()
                ^ Long.rotateLeft(entity.getUUID().getLeastSignificantBits(), 1);
        if (seed == 0L) {
            seed = 1L;
        }
        LootContext context = new LootContext.Builder(params).withOptionalRandomSeed(seed).create(tableId);

        List<ItemStack> items = new ArrayList<>();
        table.getRandomItemsRaw(context, items::add);
        items.removeIf(ItemStack::isEmpty);
        return mergeSame(items);
    }

    /**
     * Merges equal stacks of one roll into single ones, so the card shows one icon with the total
     * amount instead of the same fish twice, and the drop never carries a stack above its own limit.
     */
    private static List<ItemStack> mergeSame(List<ItemStack> items) {
        List<ItemStack> merged = new ArrayList<>(items.size());
        for (ItemStack item : items) {
            ItemStack rest = item.copy();
            for (ItemStack into : merged) {
                if (rest.isEmpty()) {
                    break;
                }
                if (!ItemStack.isSameItemSameTags(into, rest)) {
                    continue;
                }
                int room = into.getMaxStackSize() - into.getCount();
                if (room <= 0) {
                    continue;
                }
                int moved = Math.min(room, rest.getCount());
                into.grow(moved);
                rest.shrink(moved);
            }
            if (!rest.isEmpty()) {
                merged.add(rest);
            }
        }
        return merged;
    }

    /**
     * Keeps the promise at the only point where it can be kept: the loot roll itself.
     *
     * <p>Called from {@code LootTableFateMixin} at the top of the roll. If the body's fate belongs
     * to the killer - the caster, or that caster's shadow clone - the fate stacks are fed into the
     * roll and the vanilla generation is skipped. Everything downstream then sees exactly the card's
     * stacks: vanilla spawns them, the pack's telekinesis carries them to the caster, and a clone's
     * kill ends up in the clone's bag through {@code ShadowCloneEvents}.</p>
     *
     * @return whether the fate replaced the generated loot
     */
    public static boolean feedFate(LootContext context, Consumer<ItemStack> sink) {
        if (!(context.getParamOrNull(LootContextParams.THIS_ENTITY) instanceof LivingEntity body)) {
            return false;
        }
        if (!body.isDeadOrDying()) {
            return false;
        }
        Fate fate = FATE.get(body.getUUID());
        if (fate == null) {
            return false;
        }
        Entity killer = context.getParamOrNull(LootContextParams.KILLER_ENTITY);
        Player lastPlayer = context.getParamOrNull(LootContextParams.LAST_DAMAGE_PLAYER);
        Entity credit = body.getKillCredit();
        if (!ownsKill(fate, killer) && !ownsKill(fate, lastPlayer)
                && owningClone(fate, killer) == null && owningClone(fate, credit) == null) {
            return false;
        }
        ServerLevel level = context.getLevel();
        if (!fate.level().equals(level.dimension())) {
            // The same uuid in another level is not the body this fate was read for.
            return false;
        }
        if (fate.until() < level.getGameTime()) {
            FATE.remove(body.getUUID());
            return false;
        }
        FATE.remove(body.getUUID());
        clearCard(level, fate, body.getId());

        for (ItemStack stack : fate.items()) {
            if (!stack.isEmpty()) {
                sink.accept(stack.copy());
            }
        }
        return true;
    }

    /** The card is done: remove it, or it would linger over a body that is already gone. */
    private static void clearCard(ServerLevel level, Fate fate, int entityId) {
        Map<ResourceKey<Level>, Map<Integer, List<ItemStack>>> byLevel = LAST_SENT.get(fate.caster());
        if (byLevel != null) {
            Map<Integer, List<ItemStack>> cards = byLevel.get(fate.level());
            if (cards != null) {
                cards.remove(entityId);
                if (cards.isEmpty()) {
                    byLevel.remove(fate.level());
                }
            }
            if (byLevel.isEmpty()) {
                LAST_SENT.remove(fate.caster());
            }
        }
        ServerPlayer caster = level.getServer().getPlayerList().getPlayer(fate.caster());
        if (caster != null) {
            sendCard(caster, entityId, List.of());
        }
    }

    /** @return the caster's shadow clone that made this kill, or null. */
    private static ShadowCloneEntity owningClone(Fate fate, @Nullable Entity killer) {
        if (killer instanceof ShadowCloneEntity clone
                && clone.getOwnerUUID().filter(fate.caster()::equals).isPresent()) {
            return clone;
        }
        return null;
    }

    /**
     * @return whether this kill belongs to the caster who read the fate.
     */
    private static boolean ownsKill(Fate fate, @Nullable Entity killer) {
        return killer != null && killer.getUUID().equals(fate.caster());
    }

    private static boolean listsEqual(List<ItemStack> a, List<ItemStack> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            ItemStack sa = a.get(i);
            ItemStack sb = b.get(i);
            if (sa.getCount() != sb.getCount()) {
                return false;
            }
            if (!ItemStack.isSameItemSameTags(sa, sb)) {
                return false;
            }
        }
        return true;
    }

    private static List<ItemStack> copyList(List<ItemStack> in) {
        List<ItemStack> out = new ArrayList<>(in.size());
        for (ItemStack stack : in) {
            out.add(stack.copy());
        }
        return out;
    }
}
