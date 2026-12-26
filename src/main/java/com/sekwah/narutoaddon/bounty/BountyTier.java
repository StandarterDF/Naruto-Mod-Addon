package com.sekwah.narutoaddon.bounty;

import java.util.Random;

/**
 * Difficulty ladder of a cartographer's bounty: what a note costs, how far it sends the hunter,
 * who waits at the marked spot and what the kill is worth.
 *
 * <p>Tiers map one to one onto the five levels of a vanilla cartographer: row 1 is bought from a
 * novice, row 5 from a master. Rows 1-2 are mini-bosses, rows 3-5 are bosses with a boss bar.</p>
 */
public enum BountyTier {

    T1(1, "naruto.bounty.rank.t1", 6, 150, 300, 3, 5, 0.25f, 1.35f, 1.20f, 1,
            0, 0, 0.20f, 0.00f, 0.00f, false,
            "minecraft:vindicator", "minecraft:zombie", "minecraft:husk", "minecraft:skeleton"),
    T2(2, "naruto.bounty.rank.t2", 10, 300, 500, 5, 8, 0.30f, 1.60f, 1.30f, 1,
            0, 1, 0.35f, 0.00f, 0.05f, false,
            "minecraft:vindicator", "minecraft:vindicator", "minecraft:zombie", "minecraft:husk",
            "minecraft:skeleton", "minecraft:pillager"),
    T3(3, "naruto.bounty.rank.t3", 16, 450, 700, 8, 10, 0.35f, 2.10f, 1.50f, 2,
            1, 3, 0.55f, 0.10f, 0.15f, true,
            "minecraft:vindicator", "minecraft:vindicator", "minecraft:zombie", "minecraft:husk",
            "minecraft:drowned", "minecraft:skeleton", "minecraft:stray", "minecraft:pillager"),
    T4(4, "naruto.bounty.rank.t4", 24, 650, 950, 10, 12, 0.40f, 2.80f, 1.80f, 2,
            3, 5, 1.00f, 0.30f, 0.30f, true,
            "minecraft:vindicator", "minecraft:vindicator", "minecraft:zombie", "minecraft:husk",
            "minecraft:drowned", "minecraft:skeleton", "minecraft:stray", "minecraft:pillager",
            "minecraft:wither_skeleton"),
    T5(5, "naruto.bounty.rank.t5", 32, 900, 1300, 12, 15, 0.50f, 4.00f, 2.30f, 2,
            5, 8, 1.00f, 0.60f, 0.50f, true,
            "minecraft:vindicator", "minecraft:vindicator", "minecraft:vindicator",
            "minecraft:zombie", "minecraft:husk", "minecraft:drowned", "minecraft:skeleton",
            "minecraft:stray", "minecraft:pillager", "minecraft:wither_skeleton");

    private final int id;
    private final String titleKey;
    private final int price;
    private final int minDistance;
    private final int maxDistance;
    private final int xpMin;
    private final int xpMax;
    private final float dropChance;
    private final float healthMult;
    private final float damageMult;
    private final int hintCount;
    private final int gatesMin;
    private final int gatesMax;
    private final float eyeChance;
    private final float mangekyoChance;
    private final float namedWeaponChance;
    private final boolean bossBar;
    private final String[] bodies;

    BountyTier(int id, String titleKey, int price, int minDistance, int maxDistance,
               int xpMin, int xpMax, float dropChance, float healthMult, float damageMult,
               int hintCount, int gatesMin, int gatesMax, float eyeChance, float mangekyoChance,
               float namedWeaponChance, boolean bossBar, String... bodies) {
        this.id = id;
        this.titleKey = titleKey;
        this.price = price;
        this.minDistance = minDistance;
        this.maxDistance = maxDistance;
        this.xpMin = xpMin;
        this.xpMax = xpMax;
        this.dropChance = dropChance;
        this.healthMult = healthMult;
        this.damageMult = damageMult;
        this.hintCount = hintCount;
        this.gatesMin = gatesMin;
        this.gatesMax = gatesMax;
        this.eyeChance = eyeChance;
        this.mangekyoChance = mangekyoChance;
        this.namedWeaponChance = namedWeaponChance;
        this.bossBar = bossBar;
        this.bodies = bodies;
    }

    /** Looks a tier up by its 1-5 number; out-of-range values clamp to the nearest row. */
    public static BountyTier byId(int tier) {
        BountyTier[] values = values();
        return values[Math.max(0, Math.min(values.length - 1, tier - 1))];
    }

    public int id() {
        return this.id;
    }

    public String titleKey() {
        return this.titleKey;
    }

    public int price() {
        return this.price;
    }

    public int minDistance() {
        return this.minDistance;
    }

    public int maxDistance() {
        return this.maxDistance;
    }

    public int xpMin() {
        return this.xpMin;
    }

    public int xpMax() {
        return this.xpMax;
    }

    public float dropChance() {
        return this.dropChance;
    }

    public float healthMult() {
        return this.healthMult;
    }

    public float damageMult() {
        return this.damageMult;
    }

    public int hintCount() {
        return this.hintCount;
    }

    public int gatesMin() {
        return this.gatesMin;
    }

    public int gatesMax() {
        return this.gatesMax;
    }

    public float eyeChance() {
        return this.eyeChance;
    }

    public float mangekyoChance() {
        return this.mangekyoChance;
    }

    public float namedWeaponChance() {
        return this.namedWeaponChance;
    }

    public boolean hasBossBar() {
        return this.bossBar;
    }

    /** One body from this tier's humanoid pool; all of them can hold a weapon. */
    public String pickBody(Random random) {
        return this.bodies[random.nextInt(this.bodies.length)];
    }
}
