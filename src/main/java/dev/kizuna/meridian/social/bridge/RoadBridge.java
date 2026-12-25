package dev.kizuna.meridian.social.bridge;

import dev.kizuna.meridian.roads.api.RoadLines;
import dev.kizuna.meridian.social.Social;
import dev.kizuna.meridian.social.place.Place;
import dev.kizuna.meridian.social.rules.WayRules;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

/**
 * 和铺路的接头只在这一个类里：他脚边有铺好的路，就说得出这条路两头通到哪。
 * 只读铺路仓现成的查询，不载区块；没铺的、过水的那几段铺路仓自己就不算。
 */
public final class RoadBridge {
    /** 路离他这么近才算他认得的路。 */
    private static final double RADIUS = 48;
    /** 沿路往两头各看这么远，拿那一点定「往哪头走」。 */
    private static final double REACH = 96;

    private RoadBridge() { }

    public static void register() {
        Social.places(RoadBridge::ends);
    }

    private static List<Place> ends(ServerLevel level, BlockPos near) {
        return RoadLines.nearest(level, near, RADIUS, REACH).map(stretch -> {
            List<Place> ends = new ArrayList<>();
            int[][] heads = WayRules.heads(stretch.points());
            ends.add(end(stretch.route() + "|from", stretch.from(), heads[0], near));
            ends.add(end(stretch.route() + "|to", stretch.to(), heads[1], near));
            return ends;
        }).orElse(List.of());
    }

    private static Place end(String key, String name, int[] head, BlockPos near) {
        return new Place("meridian_roads:" + key, Component.literal(name), new BlockPos(head[0], near.getY(), head[1]), true);
    }
}
