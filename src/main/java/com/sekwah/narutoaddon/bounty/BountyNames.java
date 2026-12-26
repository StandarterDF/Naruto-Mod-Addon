package com.sekwah.narutoaddon.bounty;

import net.minecraft.util.RandomSource;

/**
 * Random name generator for bounty targets: a given name followed by a family name. The pools
 * below combine into more than a thousand distinct targets, so two notes side by side almost
 * never name the same shinobi.
 *
 * <p>Names are proper nouns stored as plain text in the contract, not translation keys: the same
 * "Akira Hoshino" reads the same in every language.</p>
 */
public final class BountyNames {

    private static final String[] GIVEN = {
            "Akira", "Aoi", "Daichi", "Emi", "Fumiko", "Goro", "Hana", "Haruki", "Haruto", "Hayato",
            "Hikari", "Hiro", "Hotaru", "Isamu", "Itsuki", "Jin", "Kaede", "Kaito", "Kaze", "Kei",
            "Kenji", "Kenta", "Kira", "Kohaku", "Kotone", "Kurenai", "Masaru", "Mayu", "Mei",
            "Minato", "Minoru", "Mio", "Nao", "Naoki", "Natsuki", "Nori", "Rei", "Ren", "Riku",
            "Rin", "Ryo", "Sachi", "Sakura", "Satoshi", "Shin", "Sora", "Sota", "Taiga", "Taro",
            "Tsubaki", "Yuki", "Yuna", "Yuto", "Zen"
    };

    private static final String[] FAMILY = {
            "Amano", "Aoki", "Chiba", "Endo", "Fujita", "Fukuda", "Hasegawa", "Hashimoto", "Hayashi",
            "Hoshino", "Igarashi", "Ikeda", "Inoue", "Ishida", "Ishikawa", "Ito", "Iwata", "Kato",
            "Kawano", "Kimura", "Kobayashi", "Kondo", "Kuroda", "Maeda", "Matsumoto", "Mori",
            "Murakami", "Nakano", "Nakamura", "Nishimura", "Ogawa", "Okada", "Ono", "Sakamoto",
            "Sasaki", "Sato", "Shimizu", "Sugiyama", "Suzuki", "Takahashi", "Tanaka", "Takeda",
            "Tamura", "Ueda", "Watanabe", "Yamada", "Yamamoto", "Yasuda", "Yoshida", "Yoshikawa"
    };

    private BountyNames() {
    }

    public static String generate(RandomSource random) {
        return GIVEN[random.nextInt(GIVEN.length)] + " " + FAMILY[random.nextInt(FAMILY.length)];
    }
}
