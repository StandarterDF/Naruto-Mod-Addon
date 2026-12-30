package com.sekwah.narutoaddon.bounty;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * One cartographer's contract: who is wanted, where, what the kill pays and how far the hunt has
 * come. The same NBT layout is used on the paper note (where the state is always "ready") and in
 * the ninja's tablet journal.
 */
public final class BountyContract {

    public static final int STATE_READY = 0;
    public static final int STATE_SPAWNED = 1;
    public static final int STATE_COMPLETED = 2;
    public static final int STATE_FAILED = 3;

    private final UUID id;
    private final int tier;
    private final String name;
    private final long seed;
    private final String body;
    private final int x;
    private final int y;
    private final int z;
    private final String dimension;
    private final int xpReward;
    private final String rewardItem;
    private final List<ContractProfile.Hint> hints;
    private int state;
    private String mobUuid;
    /** Last known position of the spawned target, kept so an unloaded target can still be found. */
    private double mobX;
    private double mobY;
    private double mobZ;

    private BountyContract(UUID id, int tier, String name, long seed, String body, int x, int y, int z,
                           String dimension, int xpReward, String rewardItem,
                           List<ContractProfile.Hint> hints, int state, String mobUuid,
                           double mobX, double mobY, double mobZ) {
        this.id = id;
        this.tier = tier;
        this.name = name;
        this.seed = seed;
        this.body = body;
        this.x = x;
        this.y = y;
        this.z = z;
        this.dimension = dimension;
        this.xpReward = xpReward;
        this.rewardItem = rewardItem;
        this.hints = Collections.unmodifiableList(new ArrayList<>(hints));
        this.state = state;
        this.mobUuid = mobUuid == null ? "" : mobUuid;
        this.mobX = mobX;
        this.mobY = mobY;
        this.mobZ = mobZ;
    }

    /**
     * Writes a new contract around a spot picked in the wild near the cartographer's village.
     *
     * @return the contract, or null when no land spot could be found at all
     */
    public static BountyContract createFor(RandomSource random, BountyTier tier, ServerLevel level,
                                           BlockPos origin) {
        BlockPos spot = pickSpot(random, tier, level, origin);
        if (spot == null) {
            return null;
        }
        long seed = random.nextLong();
        String body = tier.pickBody(new java.util.Random(seed ^ 0x9E3779B97F4A7C15L));
        ContractProfile profile = ContractProfile.roll(seed, tier.id(), body);
        String name = BountyNames.generate(random);
        int xpRoll = tier.xpMin() + random.nextInt(tier.xpMax() - tier.xpMin() + 1);
        Item reward = BountyLoot.rollRewardItem(tier.id(), random);
        String rewardId = ForgeRegistries.ITEMS.getKey(reward).toString();
        return new BountyContract(UUID.randomUUID(), tier.id(), name, seed, body,
                spot.getX(), spot.getY(), spot.getZ(), level.dimension().location().toString(),
                xpRoll, rewardId, profile.hints, STATE_READY, "",
                spot.getX() + 0.5d, spot.getY(), spot.getZ() + 0.5d);
    }

    private static BlockPos pickSpot(RandomSource random, BountyTier tier, ServerLevel level,
                                     BlockPos origin) {
        BlockPos fallback = null;
        // Both the heightmap and the biome are asked from the world generator rather than from a
        // chunk: writing a note at restock must never load the far-away target chunk.
        var chunkSource = level.getChunkSource();
        var generator = chunkSource.getGenerator();
        var randomState = chunkSource.randomState();
        for (int attempt = 0; attempt < 48; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2.0d;
            double distance = tier.minDistance()
                    + random.nextDouble() * (tier.maxDistance() - tier.minDistance());
            int x = origin.getX() + (int) Math.round(Math.cos(angle) * distance);
            int z = origin.getZ() + (int) Math.round(Math.sin(angle) * distance);
            BlockPos probe = new BlockPos(x, origin.getY(), z);
            if (!level.getWorldBorder().isWithinBounds(probe)) {
                continue;
            }
            int surfaceY = generator.getFirstFreeHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG,
                    level, randomState);
            BlockPos surface = new BlockPos(x, surfaceY, z);
            if (fallback == null) {
                fallback = surface;
            }
            Holder<Biome> biome = generator.getBiomeSource().getNoiseBiome(x >> 2, surfaceY >> 2,
                    z >> 2, randomState.sampler());
            if (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_RIVER)) {
                continue;
            }
            return surface;
        }
        return fallback;
    }

    public UUID getId() {
        return this.id;
    }

    public int getTier() {
        return this.tier;
    }

    public String getName() {
        return this.name;
    }

    public long getSeed() {
        return this.seed;
    }

    public String getBody() {
        return this.body;
    }

    public int getX() {
        return this.x;
    }

    public int getY() {
        return this.y;
    }

    public int getZ() {
        return this.z;
    }

    public String getDimension() {
        return this.dimension;
    }

    /** Rolled reward in level units, before the killer's contribution share is applied. */
    public int getXpReward() {
        return this.xpReward;
    }

    /**
     * Experience paid per rolled reward level. Kept flat instead of reading the killer's level
     * curve: five levels at level 100 cost thousands of points and would let a boss farm hand out
     * five free levels every kill.
     */
    public static final int EXPERIENCE_PER_LEVEL = 20;

    /** Fixed experience equivalent of {@link #getXpReward()}, before the killer's share is applied. */
    public int getExperienceReward() {
        return this.xpReward * EXPERIENCE_PER_LEVEL;
    }

    /** Registry id of the one item this target can drop. */
    public String getRewardItem() {
        return this.rewardItem;
    }

    public List<ContractProfile.Hint> getHints() {
        return this.hints;
    }

    public int getState() {
        return this.state;
    }

    public void setState(int state) {
        this.state = state;
    }

    public String getMobUuid() {
        return this.mobUuid;
    }

    public void setMobUuid(String mobUuid) {
        this.mobUuid = mobUuid == null ? "" : mobUuid;
    }

    public double getMobX() {
        return this.mobX;
    }

    public double getMobY() {
        return this.mobY;
    }

    public double getMobZ() {
        return this.mobZ;
    }

    public void setMobPos(double x, double y, double z) {
        this.mobX = x;
        this.mobY = y;
        this.mobZ = z;
    }

    public boolean isActive() {
        return this.state == STATE_READY || this.state == STATE_SPAWNED;
    }

    public boolean isFinished() {
        return this.state == STATE_COMPLETED || this.state == STATE_FAILED;
    }

    public BountyContract copyForNote() {
        return new BountyContract(this.id, this.tier, this.name, this.seed, this.body, this.x, this.y,
                this.z, this.dimension, this.xpReward, this.rewardItem, this.hints, STATE_READY, "",
                this.x + 0.5d, this.y, this.z + 0.5d);
    }

    public CompoundTag serializeNBT() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Id", this.id);
        tag.putInt("Tier", this.tier);
        tag.putString("Name", this.name);
        tag.putLong("Seed", this.seed);
        tag.putString("Body", this.body);
        tag.putInt("X", this.x);
        tag.putInt("Y", this.y);
        tag.putInt("Z", this.z);
        tag.putString("Dim", this.dimension);
        tag.putInt("Xp", this.xpReward);
        tag.putString("Reward", this.rewardItem);
        tag.putInt("State", this.state);
        tag.putString("Mob", this.mobUuid);
        tag.putDouble("MobX", this.mobX);
        tag.putDouble("MobY", this.mobY);
        tag.putDouble("MobZ", this.mobZ);
        ListTag hintList = new ListTag();
        for (ContractProfile.Hint hint : this.hints) {
            CompoundTag entry = new CompoundTag();
            entry.putString("Id", hint.id());
            entry.putString("Arg", hint.arg() == null ? "" : hint.arg());
            hintList.add(entry);
        }
        tag.put("Hints", hintList);
        return tag;
    }

    public static BountyContract deserializeNBT(CompoundTag tag) {
        if (tag == null || !tag.hasUUID("Id")) {
            return null;
        }
        UUID id;
        try {
            id = tag.getUUID("Id");
        } catch (IllegalArgumentException broken) {
            return null;
        }
        List<ContractProfile.Hint> hints = new ArrayList<>();
        ListTag hintList = tag.getList("Hints", Tag.TAG_COMPOUND);
        for (int i = 0; i < hintList.size(); i++) {
            CompoundTag entry = hintList.getCompound(i);
            hints.add(new ContractProfile.Hint(entry.getString("Id"), entry.getString("Arg")));
        }
        int x = tag.getInt("X");
        int y = tag.getInt("Y");
        int z = tag.getInt("Z");
        double mobX = tag.contains("MobX") ? tag.getDouble("MobX") : x + 0.5d;
        double mobY = tag.contains("MobY") ? tag.getDouble("MobY") : y;
        double mobZ = tag.contains("MobZ") ? tag.getDouble("MobZ") : z + 0.5d;
        return new BountyContract(id, tag.getInt("Tier"), tag.getString("Name"), tag.getLong("Seed"),
                tag.getString("Body"), x, y, z,
                tag.getString("Dim"), tag.getInt("Xp"), tag.getString("Reward"), hints,
                tag.getInt("State"), tag.getString("Mob"), mobX, mobY, mobZ);
    }

}
