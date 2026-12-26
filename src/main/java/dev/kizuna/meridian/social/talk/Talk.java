package dev.kizuna.meridian.social.talk;

import dev.kizuna.meridian.humanoid.fabric.HumanoidSpeech;
import dev.kizuna.meridian.social.person.Person;
import dev.kizuna.meridian.social.person.Voice;
import dev.kizuna.meridian.social.rules.Attitude;
import dev.kizuna.meridian.social.bridge.BodyBridge;
import dev.kizuna.meridian.social.rules.ArmRules;
import dev.kizuna.meridian.social.rules.Fact;
import dev.kizuna.meridian.social.rules.GestureRules;
import dev.kizuna.meridian.social.rules.TalkRules;
import dev.kizuna.playeranimation.mobs.MobIdlePoses;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

/** 一场搭话：一名玩家和一位人物。只在服务端主线程用。 */
public final class Talk {
    /** 窗里留他最近说的这么多句。 */
    private static final int KEPT = 4;
    private static final int PICKS = 60;
    private final UUID id = UUID.randomUUID();
    private final ServerPlayer player;
    private final Mob mob;
    private final Person person;
    private final Attitude attitude;
    private final Deque<Component> lines = new ArrayDeque<>();
    private final Map<Fact, Integer> said = new EnumMap<>(Fact.class);
    private final int seed;
    /** 他转过身来的那一刻（服务器刻）。 */
    private final int turnedAt;
    private int touchedAt;
    /** 这一刻起手势；负数是没有要做的。 */
    private int gestureAt = -1;
    /** 到点做哪个手势；空着是说话手势。 */
    private String gesture;
    /** 这场搭话里他做过的专门手势，旧的在前。 */
    private final List<String> gestured = new ArrayList<>();
    /** 上一个专门手势起手的那一刻；负数是还没做过。 */
    private int gesturedAt = -1;
    /** 这场搭话里问路已经指过的几处。 */
    private final Set<String> told = new HashSet<>();
    private boolean over;
    /** 客人直奔买卖来的：只开交易窗，不开搭话窗；交易窗一关，这场也就散了。 */
    private boolean shopping;

    Talk(ServerPlayer player, Mob mob, Person person, Attitude attitude, int now) {
        this.player = player;
        this.mob = mob;
        this.person = person;
        this.attitude = attitude;
        this.seed = mob.getRandom().nextInt(PICKS);
        this.turnedAt = now;
        this.touchedAt = now;
    }

    public UUID id() {
        return id;
    }

    public ServerPlayer player() {
        return player;
    }

    public Mob mob() {
        return mob;
    }

    public Person person() {
        return person;
    }

    /** 这场搭话里他对这名玩家的态度；开口时定下，谈着不变。 */
    public Attitude attitude() {
        return attitude;
    }

    public boolean over() {
        return over;
    }

    /** 这一场只开着交易窗，搭话窗没开过。 */
    public boolean shopping() {
        return shopping;
    }

    void shop(boolean only) {
        shopping = only;
    }

    /** 买着东西想说话了（交易窗已经关掉）：他招呼一声，搭话窗开出来。 */
    public void chat() {
        if (!over && shopping) {
            shopping = false;
            touch();
            say(Fact.GREET);
        }
    }

    /** 招呼、告辞各有两段的，这场搭话按这个数挑一段。 */
    public int pick() {
        return seed;
    }

    /** 这场搭话里他做过的专门手势（已经按哪只手使得上劲挑过版本），旧的在前；轮着来的说话手势不记。 */
    public List<String> gestured() {
        return List.copyOf(gestured);
    }

    /** 他最近说的几句，旧的在前。 */
    public List<Component> lines() {
        return List.copyOf(lines);
    }

    /** 他说一句这类话；同一类备了几句的轮着说。args 填进句子里。 */
    public void say(Fact fact, Object... args) {
        say(line(fact, args));
    }

    /** 取他这类话的下一句，不说出口；要配专门手势的自己取了句子再 {@link #say(Component, String)}。 */
    public Component line(Fact fact, Object... args) {
        int count = said.merge(fact, 1, Integer::sum);
        return person.voice().line(mob, player, fact, attitude, seed + count, args);
    }

    /** 他说这一句：进窗里、出在头顶，手上跟一个说话的手势。没话可说的（{@link Voice#SILENT}）只做手势。 */
    public void say(Component line) {
        say(line, null);
    }

    /**
     * @param gesture 这句话配的专门手势（PA-Mobs 的一次性手势名，播 {@code gesture_<名>}）；空着就从说话手势里轮一个
     */
    public void say(Component line, String gesture) {
        this.gesture = gesture;
        if (!line.equals(Voice.SILENT)) {
            lines.addLast(line);
            while (lines.size() > KEPT) {
                lines.removeFirst();
            }
            HumanoidSpeech.SPOKE.invoker().spoke(mob, player, line);
        }
        gestureAt = Math.max(now(), turnedAt + TalkRules.GESTURE_DELAY);
        if (!over) {
            Talks.sync(this);
        }
    }

    /** 这场搭话到此为止。走得体面的（告辞、走开、等久了）他还说一句再走。 */
    public void end(TalkRules.End reason) {
        if (!over) {
            over = true;
            Talks.ended(this, reason);
        }
    }

    /** 这一处这场搭话里指过了没有。 */
    public boolean told(String place) {
        return told.contains(place);
    }

    public void tell(String place) {
        told.add(place);
    }

    /**
     * 接下来要给玩家开别的窗（交易窗这类）：先调这个，玩家那头的搭话窗收起来给它让地方，那个窗关了搭话窗自己回来。
     * 不先让开的话，界面底座会把后开的窗挤到搭话窗底下去。
     */
    public void aside() {
        if (!over && !shopping) {
            Talks.aside(this);
        }
    }

    /** 玩家正和他做着别的事（开着交易窗）：算作一直在理他，不按久不理收场。 */
    public void keep() {
        touch();
    }

    void touch() {
        touchedAt = now();
    }

    int idle() {
        return now() - touchedAt;
    }

    /** 到点就起手势。 */
    void gesture() {
        if (gestureAt >= 0 && now() >= gestureAt) {
            gestureAt = -1;
            if (gesture == null) {
                MobIdlePoses.talk(mob);
            } else {
                // 平常做这段的那只手伤了、乏了就换另一只手。
                ArmRules.Arms arms = BodyBridge.arms(mob);
                String handed = GestureRules.handed(gesture, arms.left(), arms.right());
                mob.addTag(MobIdlePoses.GESTURE_PREFIX + handed);
                gestured.add(handed);
                gesturedAt = now();
            }
        }
    }

    /** 该做的手势都做完了（没有排着的，上一段也播够了刻数）；告辞时等到这一刻才放他迈步。 */
    boolean settled() {
        if (gestureAt >= 0) {
            return false;
        }
        return gesturedAt < 0
                || now() - gesturedAt >= GestureRules.ticks(gestured.getLast()) + GestureRules.SETTLE;
    }

    private int now() {
        return mob.level().getServer().getTickCount();
    }
}
