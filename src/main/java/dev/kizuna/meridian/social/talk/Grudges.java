package dev.kizuna.meridian.social.talk;

import dev.kizuna.meridian.social.rules.AttitudeRules;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

/**
 * 「你打过他」：记在他身上的实体标签里，随实体存盘。只记最近打过他的几名玩家，过了一个游戏日的顺手清掉。
 * 标签写作 {@code meridian_social.struck=<玩家 UUID>@<游戏刻>}。
 */
final class Grudges {
    private static final String TAG = "meridian_social.struck=";
    private static final int KEPT = 8;

    private record Mark(String tag, UUID player, long at) { }

    private Grudges() { }

    static void remember(Mob mob, ServerPlayer striker) {
        long now = mob.level().getGameTime();
        List<Mark> marks = marks(mob);
        for (Mark mark : marks) {
            if (mark.player().equals(striker.getUUID()) || !AttitudeRules.grudging(mark.at(), now)) {
                mob.removeTag(mark.tag());
            }
        }
        marks.removeIf(mark -> mark.player().equals(striker.getUUID()) || !AttitudeRules.grudging(mark.at(), now));
        // 满了挤掉最早的那一笔。
        marks.sort(Comparator.comparingLong(Mark::at));
        while (marks.size() >= KEPT) {
            mob.removeTag(marks.removeFirst().tag());
        }
        mob.addTag(TAG + striker.getUUID() + "@" + now);
    }

    static boolean holds(Mob mob, ServerPlayer player) {
        long now = mob.level().getGameTime();
        for (Mark mark : marks(mob)) {
            if (mark.player().equals(player.getUUID()) && AttitudeRules.grudging(mark.at(), now)) {
                return true;
            }
        }
        return false;
    }

    private static List<Mark> marks(Mob mob) {
        List<Mark> marks = new ArrayList<>();
        for (String tag : List.copyOf(mob.entityTags())) {
            if (!tag.startsWith(TAG)) {
                continue;
            }
            int split = tag.indexOf('@');
            try {
                marks.add(new Mark(tag, UUID.fromString(tag.substring(TAG.length(), split)),
                        Long.parseLong(tag.substring(split + 1))));
            } catch (RuntimeException broken) {
                // 写坏的标签留着也没用。
                mob.removeTag(tag);
            }
        }
        return marks;
    }
}
