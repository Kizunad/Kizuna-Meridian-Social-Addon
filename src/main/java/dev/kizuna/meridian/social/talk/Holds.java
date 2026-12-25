package dev.kizuna.meridian.social.talk;

import dev.kizuna.meridian.humanoid.fabric.HumanoidTravels;
import dev.kizuna.meridian.humanoid.fabric.HumanoidVisitors;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * 搭话时把人留在原地、转向玩家，谈完原样放回：走在路上的接着走，有 AI 的开回 AI，本来就被别人摆着不动的不替他开。
 * 留人的记号是实体标签，随实体存盘；停服、崩溃后再载入时没有对应的搭话就放开，不会把人永远钉在原地。
 */
final class Holds {
    /** 正被搭话留着。 */
    static final String TAG = "meridian_social.held";
    /** 留他以前就没开 AI（剧本摆着的、被别的仓叫停的）：放的时候不动他的 AI。 */
    private static final String STILL_TAG = "meridian_social.held.still";
    /** 留他的时候他正沿路走：放的时候叫他接着走。 */
    private static final String WALKING_TAG = "meridian_social.held.walking";

    private Holds() { }

    static void hold(Mob mob, LivingEntity to) {
        if (mob.entityTags().contains(TAG)) {
            return;
        }
        boolean walking = HumanoidTravels.phase(mob.getUUID()).filter(HumanoidTravels.Phase.WALKING::equals).isPresent();
        if (walking) {
            HumanoidTravels.pause(mob.getUUID(), to);
            mob.addTag(WALKING_TAG);
        } else {
            if (mob.isNoAi()) {
                mob.addTag(STILL_TAG);
            }
            face(mob, to);
            HumanoidVisitors.halt(mob);
        }
        mob.addTag(TAG);
    }

    static void release(Mob mob) {
        if (!mob.removeTag(TAG)) {
            return;
        }
        boolean still = mob.removeTag(STILL_TAG);
        if (mob.removeTag(WALKING_TAG)) {
            // 路上的记录还在就照原路接着走；不在了（重进服后没人认领）就只把 AI 开回来。
            if (HumanoidTravels.phase(mob.getUUID()).isPresent()) {
                HumanoidTravels.resume(mob.getUUID());
                return;
            }
        }
        if (!still) {
            mob.setNoAi(false /* noAi */);
        }
    }

    /** 关 AI 以前直接把身子和头转过去，关了以后看向控制不再转。 */
    private static void face(Mob mob, LivingEntity to) {
        Vec3 delta = to.position().subtract(mob.position());
        float yaw = (float) (Mth.atan2(delta.z, delta.x) * Mth.RAD_TO_DEG) - 90.0F;
        mob.setYRot(yaw);
        mob.setYHeadRot(yaw);
        mob.setYBodyRot(yaw);
    }
}
