package dev.kizuna.meridian.social.bridge;

import dev.kizuna.meridian.peddler.PeddlerVisits;
import dev.kizuna.meridian.social.Social;

/**
 * 和行脚货郎的接头只在这一个类里：货郎是带着离场时刻的流浪商人，右键归货郎仓自己开摊。
 * 他身上没有标签可认，这里问货郎仓，免得把他当成寻常的流浪商人、在准星旁提示能搭话。
 */
public final class PeddlerBridge {
    private PeddlerBridge() { }

    public static void register() {
        Social.reserve(PeddlerVisits::peddler);
    }
}
