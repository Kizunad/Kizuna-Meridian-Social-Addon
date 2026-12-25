package dev.kizuna.meridian.social.place;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/**
 * 问路时说得出名字的一处。
 *
 * @param key    这一处的键，同一世界里不重样；一场搭话里说过哪几处按它记
 * @param name   人嘴里怎么叫它
 * @param at     大致在哪，只用来算方位和远近；顺路去的是沿路往那头走出一段的地方
 * @param byRoad 顺着脚边铺好的路走就到：他只说得出往哪头走，远近说不上
 */
public record Place(String key, Component name, BlockPos at, boolean byRoad) {
    public Place(String key, Component name, BlockPos at) {
        this(key, name, at, false);
    }
}
