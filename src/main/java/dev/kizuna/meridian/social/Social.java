package dev.kizuna.meridian.social;

import dev.kizuna.meridian.social.act.SocialAct;
import dev.kizuna.meridian.social.act.SocialActs;
import dev.kizuna.meridian.social.person.Person;
import dev.kizuna.meridian.social.person.Persons;
import dev.kizuna.meridian.social.place.PlaceSource;
import dev.kizuna.meridian.social.place.Places;
import dev.kizuna.meridian.social.talk.Standing;
import dev.kizuna.meridian.social.talk.Talk;
import dev.kizuna.meridian.social.talk.Talks;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

/** 各仓接进搭话的公开入口。登记类的在模组初始化时调，其余只在服务端主线程调。 */
public final class Social {
    private Social() { }

    /** 登记一位自带说话方式的人物；数据包里写不出来的（话要看场上情形的）走这里。 */
    public static void define(Person person) {
        Persons.define(person);
    }

    /** 把场上这个人指成某位人物，记在实体标签里，重进服还认得。 */
    public static void assign(Mob mob, Identifier person) {
        Persons.assign(mob, person);
    }

    /** 登记搭话窗里的一件事。 */
    public static void act(SocialAct act) {
        SocialActs.register(act);
    }

    /** 登记声望来源：凭玩家的名声定态度的底。只留最后登记的一个。 */
    public static void standing(Standing source) {
        Talks.standing(source);
    }

    /**
     * 玩家对这个人伸手搭话，和右键是同一个入口；宿主自己接了右键、想转给搭话时调。
     *
     * @return 这一下归这里管了（开了交易窗或搭话窗，或他不理、顾不上）；不是登记过的人物、或者只有原版交易的人返回 false
     */
    public static boolean approach(ServerPlayer player, Mob mob) {
        return Talks.approach(player, mob);
    }

    /** 有主的人按种类不认，见 {@link Persons#reserve}。 */
    public static void reserve(Predicate<Mob> reserved) {
        Persons.reserve(reserved);
    }

    /** 登记一类问路时说得出名字的地方。 */
    public static void places(PlaceSource source) {
        Places.register(source);
    }

    /** 这个人是哪位人物；不能搭话的为空。 */
    public static Optional<Person> person(Mob mob) {
        return Persons.of(mob);
    }

    /** 这名玩家是不是正和谁谈着。 */
    public static boolean talking(ServerPlayer player) {
        return Talks.of(player).isPresent();
    }

    /** 这个人正被谁搭着话。 */
    public static Optional<Talk> talk(Mob mob) {
        return Talks.of(mob);
    }
}
