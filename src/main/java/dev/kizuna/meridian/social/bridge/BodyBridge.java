package dev.kizuna.meridian.social.bridge;

import dev.kizuna.meridian.core.Anatomy;
import dev.kizuna.meridian.core.BodySnapshot;
import dev.kizuna.meridian.core.TissueCapabilities;
import dev.kizuna.meridian.protocol.BodyProtobuf;
import dev.kizuna.meridian.protocol.pb.BodyMessages;
import dev.kizuna.meridian.server.BodyHealthHost;
import dev.kizuna.meridian.social.rules.ArmRules;
import java.util.List;
import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.LivingEntity;

/**
 * 两臂此刻的力气：读他绑着的身体，两臂肌肉现在使得出的爆发比上本来的，训练、疲劳、伤势都已算在里头。
 * 玩家和绑了身体的人都读得到；没绑身体的（或这一刻读不到）按完好算。只有这个类去问身体。
 */
public final class BodyBridge {
    private static final String ARM = "human:arm_muscle";
    private static final String LEFT = "left";
    private static final String RIGHT = "right";
    private static List<BodyHealthHost> hosts;

    private BodyBridge() { }

    public static ArmRules.Arms arms(LivingEntity entity) {
        Optional<BodyMessages.BodySnapshot> message = read(entity);
        if (message.isEmpty()) {
            return ArmRules.Arms.SOUND;
        }
        BodySnapshot body = BodyProtobuf.fromMessage(message.get());
        // 每边两个数：本来的、现在的。
        double[] left = new double[2];
        double[] right = new double[2];
        for (Anatomy.TissueDefinition tissue : body.structure().tissues()) {
            if (tissue.tags().stream().noneMatch(tag -> tag.value().equals(ARM))) {
                continue;
            }
            // 左右两臂的肌肉是同一份定义的两个实例，编号里带着哪一边。
            String id = tissue.id().value();
            double[] side = id.contains(LEFT) ? left : id.contains(RIGHT) ? right : null;
            if (side != null) {
                side[0] += tissue.capacity().burstWatts();
                side[1] += TissueCapabilities.available(body, tissue.id()).burstWatts();
            }
        }
        return new ArmRules.Arms(ratio(left), ratio(right));
    }

    private static double ratio(double[] side) {
        return side[0] <= 0 ? 1 : side[1] / side[0];
    }

    private static Optional<BodyMessages.BodySnapshot> read(LivingEntity entity) {
        if (hosts == null) {
            hosts = FabricLoader.getInstance().getEntrypoints("meridian_health_host", BodyHealthHost.class);
        }
        for (BodyHealthHost host : hosts) {
            try {
                Optional<BodyMessages.BodySnapshot> body = host.inspect(entity.getStringUUID());
                if (body.isPresent()) {
                    return body;
                }
            } catch (BodyHealthHost.Rejected refused) {
                // 这个宿主这一刻不给，问下一个。
            }
        }
        return Optional.empty();
    }
}
