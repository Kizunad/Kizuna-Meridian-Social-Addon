package dev.kizuna.meridian.social.place;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** 一类地方的来历（剧情的据点、铺好的路）：这个世界里此刻有哪几处叫得出名字。只在服务端主线程问，不许为了答话去载区块。 */
@FunctionalInterface
public interface PlaceSource {
    /**
     * @param near 被问的人站在哪；只认得身边的来历（脚边的路）拿它找，满世界都叫得出名字的不用管它
     */
    List<Place> known(ServerLevel level, BlockPos near);
}
