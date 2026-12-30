package com.sekwah.narutoaddon.client.renderer;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import com.sekwah.narutoaddon.abilities.jutsus.ByakuganAbility;
import com.sekwah.narutoaddon.abilities.jutsus.SenriganAbility;
import com.sekwah.narutoaddon.capabilities.INinjaData;
import com.sekwah.narutoaddon.capabilities.NinjaCapabilityHandler;
import com.sekwah.narutoaddon.client.ClientMobHengeData;
import com.sekwah.narutoaddon.client.ClientMorphData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The client half of henge: making a disguised player look like somebody else.
 *
 * <p>A player's skin and their model (wide or slim) are both read off the player entity itself, from
 * {@code AbstractClientPlayer#getSkinTextureLocation()} and {@code getModelName()}, and neither can be
 * swapped from outside. So instead of trying to, the vanilla render is cancelled in
 * {@link RenderPlayerEvent.Pre} and the same vanilla {@link PlayerRenderer} is asked to draw the player
 * again through a copy of itself whose only change is
 * {@link HengePlayerRenderer#getTextureLocation(AbstractClientPlayer)} - everything else about the
 * render, down to the armour, the held items and the elytra, is the ordinary code path.</p>
 *
 * <p>The copy is made twice, once per model, because the copied player may well be slim while the
 * caster is not. It is created from the renderer context Forge hands out in
 * {@code NarutoRenderEvents#addLayers}, as there is no other way to bake a player model.</p>
 *
 * <p>When the copied form is a mob rather than a player there is no model to swap, so a stand-in
 * entity of that type is kept and drawn with its own renderer in the player's place. It is parked
 * exactly where the player is and never ticked, so {@link #syncPose} carries the pose - and the limb
 * swing - over onto it every frame.</p>
 */
@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public class HengeRenderEvents {

    /** Set while the disguise render is in flight, so the nested hook knows to keep out of the way. */
    private static boolean rendering;

    private static EntityRendererProvider.Context context;
    private static HengePlayerRenderer wideRenderer;
    private static HengePlayerRenderer slimRenderer;

    /** One stand-in per player, so two people in the same mob form keep independent animations. */
    private static final Map<Integer, MobStandIn> FAKE_MOBS = new HashMap<>();

    /** One player-shaped stand-in per mob wearing a copied player's face. */
    private static final Map<Integer, PlayerStandIn> FAKE_PLAYERS = new HashMap<>();

    /** One revealed original-mob stand-in per disguise, used while a seeing eye is open. */
    private static final Map<Integer, MobStandIn> REVEALED_MOBS = new HashMap<>();

    /** Handed to us by the mod bus event, see {@code NarutoRenderEvents#addLayers}. */
    public static void setContext(EntityRendererProvider.Context rendererContext) {
        context = rendererContext;
    }

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (rendering) {
            return;
        }
        if (!(event.getEntity() instanceof AbstractClientPlayer player)) {
            return;
        }
        String morphType = ClientMorphData.type(player.getId());
        if (!morphType.isEmpty()) {
            renderAsMob(player, ClientMorphData.name(player.getId()), morphType, event);
            return;
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(null);
        if (ninjaData == null) {
            return;
        }
        String entityType = ninjaData.getHengeEntityType();
        if (!entityType.isEmpty()) {
            renderAsMob(player, ninjaData.getHengeName(), entityType, event);
            return;
        }
        FAKE_MOBS.remove(player.getId());
        String targetId = ninjaData.getHengeTarget();
        if (targetId.isEmpty()) {
            return;
        }
        UUID target;
        try {
            target = UUID.fromString(targetId);
        } catch (IllegalArgumentException malformed) {
            return;
        }
        HengePlayerRenderer renderer = renderer(isSlimModel(target));
        if (renderer == null) {
            return;
        }

        renderer.setTextureOverride(resolveSkin(target));
        event.setCanceled(true);
        rendering = true;
        try {
            float yaw = Mth.rotLerp(event.getPartialTick(), player.yRotO, player.getYRot());
            renderer.render(player, yaw, event.getPartialTick(), event.getPoseStack(),
                    event.getMultiBufferSource(), event.getPackedLight());
        } finally {
            rendering = false;
            renderer.setTextureOverride(null);
        }
    }

    /**
     * Draws a mob that cast henge on a player as that player: a remote-player stand-in carries the
     * copied skin and is posed from the mob every frame.
     */
    @SubscribeEvent
    public static void onRenderLiving(RenderLivingEvent.Pre<?, ?> event) {
        if (rendering) {
            return;
        }
        if (!(event.getEntity() instanceof Mob mob)) {
            return;
        }
        if (revealsDisguises() && ClientMobHengeData.hasOriginal(mob.getId())) {
            if (renderMobAsOriginal(mob, event)) {
                return;
            }
        }
        if (!ClientMobHengeData.hasFace(mob.getId())) {
            return;
        }
        renderMobAsPlayer(mob, event);
    }

    /**
     * Whether the local caster currently has an eye that sees through henge. Both the Byakugan and
     * the Senrigan pierce the disguise on the caster's own client; everyone else keeps seeing it.
     */
    private static boolean revealsDisguises() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return false;
        }
        INinjaData data = minecraft.player.getCapability(NinjaCapabilityHandler.NINJA_DATA)
                .resolve().orElse(null);
        return data != null && (ByakuganAbility.isActive(data) || SenriganAbility.isActive(data));
    }

    /**
     * Draws a disguised mob as the mob it really is. Like a player's mob form this uses an
     * unticked stand-in entity of the original type and carries the disguise's pose onto it every
     * frame, so the vanilla renderer supplies the true model, layers and equipment.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static boolean renderMobAsOriginal(Mob mob, RenderLivingEvent.Pre<?, ?> event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return false;
        }
        String typeId = ClientMobHengeData.originalType(mob.getId());
        MobStandIn standIn = REVEALED_MOBS.computeIfAbsent(mob.getId(), ignored -> new MobStandIn());
        if (standIn.mob == null || standIn.level != level || !typeId.equals(standIn.type)) {
            Entity created = EntityType.byString(typeId)
                    .map(type -> type.create(level)).orElse(null);
            standIn.mob = created instanceof Mob ? created : null;
            standIn.type = typeId;
            standIn.level = level;
            standIn.lastWalkTick = Long.MIN_VALUE;
        }
        if (standIn.mob == null) {
            return false;
        }
        Entity ghost = standIn.mob;
        ghost.setId(mob.getId());
        syncRevealedPose(standIn, ghost, mob);
        EntityRenderer renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(ghost);
        if (renderer == null) {
            return false;
        }
        event.setCanceled(true);
        rendering = true;
        try {
            float yaw = Mth.rotLerp(event.getPartialTick(), mob.yRotO, mob.getYRot());
            renderer.render(ghost, yaw, event.getPartialTick(), event.getPoseStack(),
                    event.getMultiBufferSource(), event.getPackedLight());
        } finally {
            rendering = false;
        }
        return true;
    }

    private static void syncRevealedPose(MobStandIn standIn, Entity ghost, Mob mob) {
        ghost.setPos(mob.getX(), mob.getY(), mob.getZ());
        ghost.setYRot(mob.getYRot());
        ghost.yRotO = mob.yRotO;
        ghost.setXRot(mob.getXRot());
        ghost.xRotO = mob.xRotO;
        ghost.tickCount = mob.tickCount;
        String trueName = ClientMobHengeData.trueName(mob.getId());
        ghost.setCustomName(trueName.isEmpty() ? mob.getCustomName() : Component.literal(trueName));
        ghost.setCustomNameVisible(!trueName.isEmpty());
        if (ghost instanceof LivingEntity living) {
            living.yBodyRot = mob.yBodyRot;
            living.yBodyRotO = mob.yBodyRotO;
            living.setYHeadRot(mob.getYHeadRot());
            living.yHeadRotO = mob.yHeadRotO;
            living.setPose(mob.getPose());
            living.swinging = mob.swinging;
            living.swingTime = mob.swingTime;
            living.attackAnim = mob.attackAnim;
            living.oAttackAnim = mob.oAttackAnim;
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                ItemStack worn = mob.getItemBySlot(slot);
                if (!ItemStack.matches(living.getItemBySlot(slot), worn)) {
                    living.setItemSlot(slot, worn);
                }
            }
            long gameTime = mob.level().getGameTime();
            if (gameTime != standIn.lastWalkTick) {
                standIn.lastWalkTick = gameTime;
                living.walkAnimation.update(mob.walkAnimation.speed(), 1.0f);
            }
        }
    }

    private static void renderMobAsPlayer(Mob mob, RenderLivingEvent.Pre<?, ?> event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        String targetId = ClientMobHengeData.targetUuid(mob.getId());
        UUID target;
        try {
            target = UUID.fromString(targetId);
        } catch (IllegalArgumentException malformed) {
            return;
        }
        String name = ClientMobHengeData.name(mob.getId());
        PlayerStandIn standIn = FAKE_PLAYERS.get(mob.getId());
        if (standIn == null || standIn.level != level || !targetId.equals(standIn.targetUuid)) {
            standIn = new PlayerStandIn();
            standIn.player = new RemotePlayer(level, new GameProfile(target, name));
            standIn.player.setId(mob.getId());
            standIn.targetUuid = targetId;
            standIn.level = level;
            standIn.lastWalkTick = Long.MIN_VALUE;
            FAKE_PLAYERS.put(mob.getId(), standIn);
        }
        RemotePlayer ghost = standIn.player;
        syncMobPose(standIn, ghost, mob);
        HengePlayerRenderer renderer = renderer(isSlimModel(target));
        if (renderer == null) {
            return;
        }
        renderer.setTextureOverride(resolveSkin(target));
        event.setCanceled(true);
        rendering = true;
        try {
            float yaw = Mth.rotLerp(event.getPartialTick(), mob.yRotO, mob.getYRot());
            renderer.render(ghost, yaw, event.getPartialTick(), event.getPoseStack(),
                    event.getMultiBufferSource(), event.getPackedLight());
        } finally {
            rendering = false;
            renderer.setTextureOverride(null);
        }
    }

    private static void syncMobPose(PlayerStandIn standIn, RemotePlayer ghost, Mob mob) {
        ghost.setPos(mob.getX(), mob.getY(), mob.getZ());
        ghost.setYRot(mob.getYRot());
        ghost.yRotO = mob.yRotO;
        ghost.setXRot(mob.getXRot());
        ghost.xRotO = mob.xRotO;
        ghost.tickCount = mob.tickCount;
        ghost.yBodyRot = mob.yBodyRot;
        ghost.yBodyRotO = mob.yBodyRotO;
        ghost.setYHeadRot(mob.getYHeadRot());
        ghost.yHeadRotO = mob.yHeadRotO;
        ghost.setPose(mob.getPose());
        ghost.swinging = mob.swinging;
        ghost.swingTime = mob.swingTime;
        ghost.attackAnim = mob.attackAnim;
        ghost.oAttackAnim = mob.oAttackAnim;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack worn = mob.getItemBySlot(slot);
            if (!ItemStack.matches(ghost.getItemBySlot(slot), worn)) {
                ghost.setItemSlot(slot, worn);
            }
        }
        long gameTime = mob.level().getGameTime();
        if (gameTime != standIn.lastWalkTick) {
            standIn.lastWalkTick = gameTime;
            ghost.walkAnimation.update(mob.walkAnimation.speed(), 1.0f);
        }
    }

    /**
     * Draws a disguised player as the mob they copied. There is no way to tell a player model to look
     * like a cow, so a stand-in entity of the copied type is kept around and its own vanilla renderer
     * is asked to draw it in the player's place - whatever model, layers and textures that mob has.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void renderAsMob(AbstractClientPlayer player, String name, String typeId,
                                    RenderPlayerEvent.Pre event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        MobStandIn standIn = standInMob(level, typeId, player.getId());
        if (standIn == null || standIn.mob == null) {
            return;
        }
        Entity mob = standIn.mob;
        // The stand-in shares the player's id so client-side lookups keyed by entity id (such as
        // the aura code in MobModeAuraLayer) read the player's own state, not a stray server id.
        mob.setId(player.getId());
        syncPose(standIn, mob, player, name);
        EntityRenderer renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(mob);
        if (renderer == null) {
            return;
        }

        event.setCanceled(true);
        rendering = true;
        try {
            float yaw = Mth.rotLerp(event.getPartialTick(), player.yRotO, player.getYRot());
            renderer.render(mob, yaw, event.getPartialTick(), event.getPoseStack(),
                    event.getMultiBufferSource(), event.getPackedLight());
            // A cancelled Pre also swallows the matching Post, so the carried beast has to be drawn
            // here or a disguised carrier would lose it on their shoulders.
            BeastCarryRenderEvents.renderCarried(player, event.getPoseStack(),
                    event.getMultiBufferSource(), event.getPackedLight(), event.getPartialTick());
        } finally {
            rendering = false;
        }
    }

    /**
     * @return the stand-in mob for one player's copied form, rebuilt when that player's type or level
     *     changes, or null if the type is not known on this client.
     */
    private static MobStandIn standInMob(ClientLevel level, String typeId, int playerId) {
        MobStandIn standIn = FAKE_MOBS.computeIfAbsent(playerId, ignored -> new MobStandIn());
        if (standIn.mob == null || standIn.level != level || !typeId.equals(standIn.type)) {
            standIn.mob = EntityType.byString(typeId).map(type -> type.create(level)).orElse(null);
            standIn.type = typeId;
            standIn.level = level;
            standIn.lastWalkTick = Long.MIN_VALUE;
        }
        return standIn;
    }

    /**
     * Puts the stand-in mob exactly where the player is standing and copy their pose onto it. The mob
     * is never ticked, so anything animated about it - the limb swing above all - has to be carried
     * over from the player here.
     */
    private static void syncPose(MobStandIn standIn, Entity mob, AbstractClientPlayer player, String name) {
        mob.setPos(player.getX(), player.getY(), player.getZ());
        mob.setYRot(player.getYRot());
        mob.yRotO = player.yRotO;
        mob.setXRot(player.getXRot());
        mob.xRotO = player.xRotO;
        mob.tickCount = player.tickCount;
        mob.setCustomName(name.isEmpty() ? null : Component.literal(name));
        mob.setCustomNameVisible(!name.isEmpty());

        if (mob instanceof LivingEntity living) {
            living.yBodyRot = player.yBodyRot;
            living.yBodyRotO = player.yBodyRotO;
            living.setYHeadRot(player.getYHeadRot());
            living.yHeadRotO = player.yHeadRotO;
            // The gear follows the owner: while a body is worn its shovel and armour sit in the
            // player's slots, and the mob renderer reads equipment from the entity it draws.
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                ItemStack worn = player.getItemBySlot(slot);
                if (!ItemStack.matches(living.getItemBySlot(slot), worn)) {
                    living.setItemSlot(slot, worn);
                }
            }
            // The limb swing is a per-tick accumulation, so it must be advanced once per tick and
            // not once per frame - feeding it every frame is what made the legs twitch far too fast.
            long gameTime = player.level().getGameTime();
            if (gameTime != standIn.lastWalkTick) {
                standIn.lastWalkTick = gameTime;
                living.walkAnimation.update(player.walkAnimation.speed(), 1.0f);
            }
        }
    }

    /**
     * The name tag has to lie as well as the skin, or the disguise falls apart the moment anyone looks
     * at it. It is only replaced while the name tag is actually being drawn, which the event
     * guarantees.
     */
    @SubscribeEvent
    public static void onRenderNameTag(RenderNameTagEvent event) {
        if (event.getEntity() instanceof Mob mob && ClientMobHengeData.has(mob.getId())) {
            if (revealsDisguises() && ClientMobHengeData.hasOriginal(mob.getId())) {
                String trueName = ClientMobHengeData.trueName(mob.getId());
                if (!trueName.isEmpty()) {
                    event.setContent(Component.literal(trueName)
                            .withStyle(event.getOriginalContent().getStyle()));
                    event.setResult(Event.Result.ALLOW);
                    return;
                }
            }
            if (!ClientMobHengeData.hasFace(mob.getId())) {
                return;
            }
            String name = ClientMobHengeData.name(mob.getId());
            if (name.isEmpty()) {
                event.setResult(Event.Result.DENY);
            } else {
                event.setContent(Component.literal(name).withStyle(event.getOriginalContent().getStyle()));
                event.setResult(Event.Result.ALLOW);
            }
            return;
        }
        if (!(event.getEntity() instanceof AbstractClientPlayer player)) {
            return;
        }
        if (ClientMorphData.has(player.getId())) {
            String name = ClientMorphData.name(player.getId());
            if (name.isEmpty()) {
                // A mob does not walk around with a player's name over its head.
                event.setResult(Event.Result.DENY);
            } else {
                event.setContent(Component.literal(name).withStyle(event.getOriginalContent().getStyle()));
            }
            return;
        }
        INinjaData ninjaData = player.getCapability(NinjaCapabilityHandler.NINJA_DATA).orElse(null);
        if (ninjaData == null || ninjaData.getHengeName().isEmpty()) {
            return;
        }
        event.setContent(Component.literal(ninjaData.getHengeName())
                .withStyle(event.getOriginalContent().getStyle()));
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clearStandIns();
    }

    @SubscribeEvent
    public static void onClone(ClientPlayerNetworkEvent.Clone event) {
        clearStandIns();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            clearStandIns();
        }
    }

    private static void clearStandIns() {
        FAKE_MOBS.clear();
        FAKE_PLAYERS.clear();
        REVEALED_MOBS.clear();
        ClientMobHengeData.clearAll();
    }

    /** @return the skin to draw, preferring whoever else on the client already knows it. */
    private static ResourceLocation resolveSkin(UUID target) {
        PlayerInfo info = playerInfo(target);
        if (info != null) {
            return info.getSkinLocation();
        }
        AbstractClientPlayer entity = loadedPlayer(target);
        if (entity != null) {
            return entity.getSkinTextureLocation();
        }
        // Nobody knows this player: their default skin still beats showing the wrong face.
        return DefaultPlayerSkin.getDefaultSkin(target);
    }

    /** @return whether the copied player uses the slim model. */
    private static boolean isSlimModel(UUID target) {
        PlayerInfo info = playerInfo(target);
        if (info != null) {
            return "slim".equals(info.getModelName());
        }
        AbstractClientPlayer entity = loadedPlayer(target);
        return entity != null && "slim".equals(entity.getModelName());
    }

    private static PlayerInfo playerInfo(UUID target) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return connection == null ? null : connection.getPlayerInfo(target);
    }

    private static AbstractClientPlayer loadedPlayer(UUID target) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return null;
        }
        Player player = level.getPlayerByUUID(target);
        return player instanceof AbstractClientPlayer clientPlayer ? clientPlayer : null;
    }

    private static HengePlayerRenderer renderer(boolean slim) {
        if (context == null) {
            return null;
        }
        if (slim) {
            if (slimRenderer == null) {
                slimRenderer = new HengePlayerRenderer(context, true);
            }
            return slimRenderer;
        }
        if (wideRenderer == null) {
            wideRenderer = new HengePlayerRenderer(context, false);
        }
        return wideRenderer;
    }

    private static final class MobStandIn {
        private Entity mob;
        private String type = "";
        private ClientLevel level;
        private long lastWalkTick = Long.MIN_VALUE;
    }

    private static final class PlayerStandIn {
        private RemotePlayer player;
        private String targetUuid = "";
        private ClientLevel level;
        private long lastWalkTick = Long.MIN_VALUE;
    }

    /**
     * An ordinary player renderer that draws one specific texture instead of the wearer's own. It is
     * only ever pointed at through {@link #onRenderPlayer}, and only for the length of one render.
     */
    private static class HengePlayerRenderer extends PlayerRenderer {

        private ResourceLocation textureOverride;

        private HengePlayerRenderer(EntityRendererProvider.Context context, boolean slim) {
            super(context, slim);
            // The custom renderer bypasses the skin renderers AddLayers decorates, so its bodies
            // (and a mob disguised as a player, which carries the mob's id) need the aura layer too.
            this.addLayer(new ModeAuraLayer(this));
        }

        private void setTextureOverride(ResourceLocation texture) {
            this.textureOverride = texture;
        }

        @Override
        public ResourceLocation getTextureLocation(AbstractClientPlayer player) {
            return this.textureOverride != null ? this.textureOverride : super.getTextureLocation(player);
        }
    }
}
