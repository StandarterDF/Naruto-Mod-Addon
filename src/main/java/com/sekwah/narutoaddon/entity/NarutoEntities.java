package com.sekwah.narutoaddon.entity;

import com.sekwah.narutoaddon.entity.item.PaperBombEntity;
import com.sekwah.narutoaddon.entity.jutsuprojectile.ChibakuTenseiEntity;
import com.sekwah.narutoaddon.entity.jutsuprojectile.ChakraOrbEntity;
import com.sekwah.narutoaddon.entity.jutsuprojectile.DharmaCubeEntity;
import com.sekwah.narutoaddon.entity.jutsuprojectile.EarthWallEntity;
import com.sekwah.narutoaddon.entity.jutsuprojectile.FireballJutsuEntity;
import com.sekwah.narutoaddon.entity.jutsuprojectile.GateTigerEntity;
import com.sekwah.narutoaddon.entity.jutsuprojectile.MindTransferProjectileEntity;
import com.sekwah.narutoaddon.entity.jutsuprojectile.RasenshurikenJutsuEntity;
import com.sekwah.narutoaddon.entity.jutsuprojectile.TailedBallEntity;
import com.sekwah.narutoaddon.entity.jutsuprojectile.TravellingArcEntity;
import com.sekwah.narutoaddon.entity.jutsuprojectile.WaterBulletJutsuEntity;
import com.sekwah.narutoaddon.entity.projectile.ExplosiveKunaiEntity;
import com.sekwah.narutoaddon.entity.projectile.MinatoKunaiEntity;
import com.sekwah.narutoaddon.entity.projectile.KunaiEntity;
import com.sekwah.narutoaddon.entity.projectile.SenbonEntity;
import com.sekwah.narutoaddon.entity.projectile.ShurikenEntity;
import com.sekwah.narutoaddon.entity.projectile.SmokeBombEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;


@Mod.EventBusSubscriber(modid = "narutoaddon", bus = Mod.EventBusSubscriber.Bus.MOD)
public class NarutoEntities {

    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, "narutoaddon");

    public static final RegistryObject<EntityType<KunaiEntity>> KUNAI = register("kunai",
            EntityType.Builder.<KunaiEntity>of(KunaiEntity::new, MobCategory.MISC).sized(0.5F, 0.5F).setTrackingRange(8));

    public static final RegistryObject<EntityType<SenbonEntity>> SENBON = register("senbon",
            EntityType.Builder.<SenbonEntity>of(SenbonEntity::new, MobCategory.MISC).sized(0.5F, 0.5F).setTrackingRange(8));

    public static final RegistryObject<EntityType<ExplosiveKunaiEntity>> EXPLOSIVE_KUNAI = register("explosive_kunai",
            EntityType.Builder.<ExplosiveKunaiEntity>of(ExplosiveKunaiEntity::new, MobCategory.MISC).sized(0.5F, 0.5F).setTrackingRange(8));

    public static final RegistryObject<EntityType<MinatoKunaiEntity>> MINATO_KUNAI = register("minato_kunai",
            EntityType.Builder.<MinatoKunaiEntity>of(MinatoKunaiEntity::new, MobCategory.MISC).sized(0.5F, 0.5F).setTrackingRange(8));

    public static final RegistryObject<EntityType<ShurikenEntity>> SHURIKEN = register("shuriken",
            EntityType.Builder.<ShurikenEntity>of(ShurikenEntity::new, MobCategory.MISC).sized(0.5F, 0.5F).setTrackingRange(8));

    public static final RegistryObject<EntityType<PaperBombEntity>> PAPER_BOMB = register("paper_bomb",
            EntityType.Builder.<PaperBombEntity>of(PaperBombEntity::new, MobCategory.MISC).fireImmune().sized(0.5F, 0.5F).setTrackingRange(10).clientTrackingRange(10));

    public static final RegistryObject<EntityType<FireballJutsuEntity>> FIREBALL_JUTSU = register("fireball_jutsu",
            EntityType.Builder.<FireballJutsuEntity>of(FireballJutsuEntity::new, MobCategory.MISC).sized(1.5F, 1.5F).clientTrackingRange(4).updateInterval(10));

    public static final RegistryObject<EntityType<WaterBulletJutsuEntity>> WATER_BULLET_JUTSU = register("water_bullet_jutsu",
            EntityType.Builder.<WaterBulletJutsuEntity>of(WaterBulletJutsuEntity::new, MobCategory.MISC).fireImmune().sized(0.3F, 0.3F).clientTrackingRange(4).updateInterval(10));

    public static final RegistryObject<EntityType<RasenshurikenJutsuEntity>> RASENSHURIKEN_JUTSU = register("rasenshuriken_jutsu",
            EntityType.Builder.<RasenshurikenJutsuEntity>of(RasenshurikenJutsuEntity::new, MobCategory.MISC).fireImmune().sized(0.6F, 0.6F).clientTrackingRange(6).updateInterval(10));

    /**
     * The thrown Tailed Beast Bomb. The rendered sphere grows to a radius of 1.0 at full charge
     * (a two-block-wide ball); the hitbox is sized 1.2 to cover it.
     */
    public static final RegistryObject<EntityType<TailedBallEntity>> TAILED_BALL = register("tailed_ball",
            EntityType.Builder.<TailedBallEntity>of(TailedBallEntity::new, MobCategory.MISC).fireImmune().sized(1.2F, 1.2F).clientTrackingRange(8).updateInterval(10));

    public static final RegistryObject<EntityType<ChakraOrbEntity>> CHAKRA_ORB = register("chakra_orb",
            EntityType.Builder.<ChakraOrbEntity>of(ChakraOrbEntity::new, MobCategory.MISC).fireImmune().sized(0.6F, 0.6F).clientTrackingRange(8).updateInterval(10));

    /** The compressed-air Daytime Tiger: a fast straight projectile with a cloud trail. */
    public static final RegistryObject<EntityType<GateTigerEntity>> GATE_TIGER = register("gate_tiger",
            EntityType.Builder.<GateTigerEntity>of(GateTigerEntity::new, MobCategory.MISC).fireImmune().sized(1.4F, 1.4F).clientTrackingRange(8).updateInterval(2));

    /**
     * The travelling wind arc. It never moves, and the front is a function of its age. Most kinds
     * draw their crescent as server particles; the Executioner's Blade's standing crescent is a
     * world-space quad in {@code TravellingArcRenderer}, so the box only has to exist for the
     * dispatcher.
     */
    public static final RegistryObject<EntityType<TravellingArcEntity>> TRAVELLING_ARC = register("travelling_arc",
            EntityType.Builder.<TravellingArcEntity>of(TravellingArcEntity::new, MobCategory.MISC).sized(0.5F, 0.5F).clientTrackingRange(8).updateInterval(10));

    public static final RegistryObject<EntityType<SubstitutionLogEntity>> SUBSTITUTION_LOG = register("substitution_log",
            EntityType.Builder.<SubstitutionLogEntity>of(SubstitutionLogEntity::new, MobCategory.MISC).fireImmune().sized(0.3F, 0.3F).clientTrackingRange(4));

    /** The pulse of a thrown mind: barely visible, no damage, gone in a second or two. */
    public static final RegistryObject<EntityType<MindTransferProjectileEntity>> MIND_TRANSFER_PROJECTILE = register("mind_transfer_projectile",
            EntityType.Builder.<MindTransferProjectileEntity>of(MindTransferProjectileEntity::new, MobCategory.MISC)
                    .fireImmune().noSummon().sized(0.25F, 0.25F).clientTrackingRange(8).updateInterval(2));

    /** The caster's empty body, left standing where the mind departed. */
    public static final RegistryObject<EntityType<MindBodyDummyEntity>> MIND_BODY_DUMMY = register("mind_body_dummy",
            EntityType.Builder.<MindBodyDummyEntity>of(MindBodyDummyEntity::new, MobCategory.MISC)
                    .fireImmune().sized(0.6F, 1.8F).clientTrackingRange(10));

    public static final RegistryObject<EntityType<ShadowCloneEntity>> SHADOW_CLONE = register("shadow_clone",
            EntityType.Builder.<ShadowCloneEntity>of(ShadowCloneEntity::new, MobCategory.CREATURE).sized(0.6F, 1.8F).clientTrackingRange(10));

    /** The captured-player servant of Impure Resurrection, rendered as the killed player. */
    public static final RegistryObject<EntityType<ImpurePlayerEntity>> IMPURE_PLAYER = register("impure_player",
            EntityType.Builder.<ImpurePlayerEntity>of(ImpurePlayerEntity::new, MobCategory.CREATURE).sized(0.6F, 1.8F).clientTrackingRange(10));

    /** The ground seal that marks where an impure summon will rise a second after the scroll is used. */
    public static final RegistryObject<EntityType<ImpureResurrectionSealEntity>> IMPURE_RESURRECTION_SEAL =
            register("impure_resurrection_seal",
                    EntityType.Builder.<ImpureResurrectionSealEntity>of(ImpureResurrectionSealEntity::new, MobCategory.MISC)
                            .fireImmune().noSummon().sized(2.2F, 0.2F).clientTrackingRange(10).updateInterval(2));

    /**
     * The log left behind by the chakra marker technique. Sized like a log standing on end.
     */
    public static final RegistryObject<EntityType<ChakraMarkerEntity>> CHAKRA_MARKER = register("chakra_marker",
            EntityType.Builder.<ChakraMarkerEntity>of(ChakraMarkerEntity::new, MobCategory.MISC).fireImmune().sized(0.5F, 1.0F).clientTrackingRange(10));

    /**
     * The separate log left at the place of death by the Senrigan deathmark. A distinct entity type
     * so it never replaces or consumes the chakra marker log.
     */
    public static final RegistryObject<EntityType<DeathmarkLogEntity>> DEATHMARK_LOG = register("deathmark_log",
            EntityType.Builder.<DeathmarkLogEntity>of(DeathmarkLogEntity::new, MobCategory.MISC).fireImmune().sized(0.5F, 1.0F).clientTrackingRange(10));

    /**
     * The bank of smoke left by the smoke screen technique. It carries no model and is never summoned,
     * only created by the technique, so it only needs a box wide enough to hold the area it hides.
     */
    public static final RegistryObject<EntityType<SmokeCloudEntity>> SMOKE_CLOUD = register("smoke_cloud",
            EntityType.Builder.<SmokeCloudEntity>of(SmokeCloudEntity::new, MobCategory.MISC).fireImmune().sized(4.5F, 3.0F).clientTrackingRange(10).updateInterval(5));

    /**
     * The thrown smoke bomb. It does nothing itself but leave a cloud, which is the point: the
     * consumable and the technique share one cloud entity.
     */
    public static final RegistryObject<EntityType<SmokeBombEntity>> SMOKE_BOMB = register("smoke_bomb",
            EntityType.Builder.<SmokeBombEntity>of(SmokeBombEntity::new, MobCategory.MISC).sized(0.25F, 0.25F).clientTrackingRange(6).updateInterval(10));

    /**
     * The invisible centre of the Chibaku Tensei ball. It carries no model and no hitbox work: the
     * ball around it is drawn by the renderer, so the box only has to be big enough not to matter.
     * The tracking range is the widest the game allows, because the ball is meant to be seen across
     * the whole valley it was cast in.
     */
    public static final RegistryObject<EntityType<ChibakuTenseiEntity>> CHIBAKU_TENSEI = register("chibaku_tensei",
            EntityType.Builder.<ChibakuTenseiEntity>of(ChibakuTenseiEntity::new, MobCategory.MISC).fireImmune().sized(6.0F, 6.0F).clientTrackingRange(32).updateInterval(2));

    public static final RegistryObject<EntityType<DharmaCubeEntity>> DHARMA_CUBE = register("dharma_cube",
            EntityType.Builder.<DharmaCubeEntity>of(DharmaCubeEntity::new, MobCategory.MISC).fireImmune().sized(2.0F, 2.0F).clientTrackingRange(16).updateInterval(2));

    /**
     * One visual block of an earth wall climbing out of the ground. It is not pickable
     * ({@code EarthWallEntity#isPickable} returns false) and is never summoned by the player: the
     * technique spawns it just before the real block is placed.
     */
    public static final RegistryObject<EntityType<EarthWallEntity>> EARTH_WALL = register("earth_wall",
            EntityType.Builder.<EarthWallEntity>of(EarthWallEntity::new, MobCategory.MISC).fireImmune().noSummon().sized(1.0F, 1.0F).clientTrackingRange(10).updateInterval(10));

    /** A planted Chakra Seal Bomb trap; no model box worth catching, only the ground rune. */
    public static final RegistryObject<EntityType<com.sekwah.narutoaddon.entity.ChakraSealBombTrapEntity>> CHAKRA_SEAL_BOMB_TRAP = register("chakra_seal_bomb_trap",
            EntityType.Builder.<com.sekwah.narutoaddon.entity.ChakraSealBombTrapEntity>of(
                    com.sekwah.narutoaddon.entity.ChakraSealBombTrapEntity::new, MobCategory.MISC)
                    .fireImmune().noSummon().sized(0.75F, 0.15F).clientTrackingRange(10).updateInterval(2));

    private static <T extends Entity> RegistryObject<EntityType<T>> register(String key, EntityType.Builder<T> builder) {
        return ENTITIES.register(key, () -> builder.build(key));
    }

    public static void register(IEventBus eventBus) {
        ENTITIES.register(eventBus);
    }

    @SubscribeEvent
    public static void entityAttributeCreation(EntityAttributeCreationEvent event) {
        event.put(SUBSTITUTION_LOG.get(), SubstitutionLogEntity.createAttributes().build());
        event.put(SHADOW_CLONE.get(), ShadowCloneEntity.createAttributes().build());
        event.put(IMPURE_PLAYER.get(), ImpurePlayerEntity.createAttributes().build());
        event.put(CHAKRA_MARKER.get(), ChakraMarkerEntity.createAttributes().build());
        event.put(DEATHMARK_LOG.get(), DeathmarkLogEntity.createAttributes().build());
        event.put(MIND_BODY_DUMMY.get(), MindBodyDummyEntity.createAttributes().build());
    }

}
