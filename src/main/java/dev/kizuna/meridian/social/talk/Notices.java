package dev.kizuna.meridian.social.talk;

import dev.kizuna.meridian.social.person.Persons;
import dev.kizuna.meridian.social.rules.TalkRules;
import dev.kizuna.playeranimation.mobs.MobIdlePoses;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 「这个人可以搭话」不写字告诉玩家：在跟前盯着他看一秒，他转头朝你点一下头，准星旁出一个小图标。
 * 他顾不上的时候（在逃、在打、睡着、记着仇）不点头、不出图标。
 */
final class Notices {
    /** 每隔这么多刻看一遍，不必每刻都算视线。 */
    private static final int EVERY = 5;
    private static final double RANGE = 4;
    /** 盯着的时候隔这么多刻重发一次图标；客户端过了这个数的一倍半没再收到就收起图标。 */
    static final int RESEND = 40;
    /** 走着的人只转头，不停下来点头。 */
    private static final double STANDING = 0.02;
    private static final String NOD = MobIdlePoses.GESTURE_PREFIX + "talk_nod";
    private static final Map<UUID, Gaze> GAZES = new HashMap<>();
    /** 「他 + 玩家」上一次点头的刻。 */
    private static final Map<String, Integer> NODDED = new HashMap<>();

    private static final class Gaze {
        private final Mob mob;
        private final int since;
        /** 还没发过图标；不拿极小的刻数顶替，拿它去减会溢出成负数，图标就永远发不出去。 */
        private boolean hinted;
        private int hintedAt;

        private Gaze(Mob mob, int since) {
            this.mob = mob;
            this.since = since;
        }
    }

    private Notices() { }

    static void tick(MinecraftServer server) {
        int now = server.getTickCount();
        if (now % EVERY != 0) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Mob seen = Talks.of(player).isPresent() || player.isSpectator() ? null : lookedAt(player);
            Gaze gaze = GAZES.get(player.getUUID());
            if (seen == null) {
                GAZES.remove(player.getUUID());
                continue;
            }
            if (gaze == null || gaze.mob != seen) {
                gaze = new Gaze(seen, now);
                GAZES.put(player.getUUID(), gaze);
            }
            if (now - gaze.since < TalkRules.NOTICE_TICKS) {
                continue;
            }
            if ((!gaze.hinted || now - gaze.hintedAt >= RESEND) && ServerPlayNetworking.canSend(player, TalkWire.Hint.TYPE)) {
                gaze.hinted = true;
                gaze.hintedAt = now;
                ServerPlayNetworking.send(player, new TalkWire.Hint(seen.getId()));
            }
            String pair = seen.getUUID() + "/" + player.getUUID();
            Integer last = NODDED.get(pair);
            if (last == null || now - last >= TalkRules.NOD_GAP) {
                NODDED.put(pair, now);
                nod(seen, player);
            }
        }
        GAZES.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        NODDED.values().removeIf(at -> now - at >= TalkRules.NOD_GAP);
    }

    /** 玩家准星对着、够得着、此刻也肯开口的那个人；没有为 null。 */
    private static Mob lookedAt(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 reach = eye.add(player.getLookAngle().scale(RANGE));
        AABB box = player.getBoundingBox().expandTowards(player.getLookAngle().scale(RANGE)).inflate(1);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, reach, box,
                entity -> entity instanceof Mob && entity.isAlive() && !entity.isSpectator(), RANGE * RANGE);
        if (hit == null || !(hit.getEntity() instanceof Mob mob) || !player.hasLineOfSight(mob)) {
            return null;
        }
        if (Persons.of(mob).isEmpty() || Talks.unavailable(mob) || Grudges.holds(mob, player)) {
            return null;
        }
        return mob;
    }

    private static void nod(Mob mob, ServerPlayer player) {
        // 有大脑的（村民这类）写看向记忆，头自己转过来；别的走看向控制。
        if (mob.getBrain().checkMemory(MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED)) {
            mob.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(player, true /* trackEyeHeight */));
        } else {
            mob.getLookControl().setLookAt(player);
        }
        if (mob.getDeltaMovement().horizontalDistanceSqr() < STANDING * STANDING && mob.onGround()) {
            mob.addTag(NOD);
        }
    }

    static void clear() {
        GAZES.clear();
        NODDED.clear();
    }
}
