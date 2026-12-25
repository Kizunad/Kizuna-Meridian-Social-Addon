package dev.kizuna.meridian.social.place;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** 问路用的地方：各仓把自己知道的登记进来，本仓不认识任何一处。 */
public final class Places {
    private static final List<PlaceSource> SOURCES = new CopyOnWriteArrayList<>();

    private Places() { }

    public static void register(PlaceSource source) {
        SOURCES.add(source);
    }

    /** 站在 near 的人此刻叫得出名字的各处。同一个名字只留一处：有路通过去的那一处优先，免得一个地方他指两回。 */
    public static List<Place> known(ServerLevel level, BlockPos near) {
        Map<String, Place> known = new LinkedHashMap<>();
        for (PlaceSource source : SOURCES) {
            for (Place place : source.known(level, near)) {
                known.merge(place.name().getString(), place, (old, fresh) -> fresh.byRoad() && !old.byRoad() ? fresh : old);
            }
        }
        return new ArrayList<>(known.values());
    }
}
