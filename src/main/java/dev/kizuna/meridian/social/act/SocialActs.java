package dev.kizuna.meridian.social.act;

import dev.kizuna.meridian.currency.TradeRejected;
import dev.kizuna.meridian.social.SocialMod;
import dev.kizuna.meridian.social.person.Person;
import dev.kizuna.meridian.social.place.Place;
import dev.kizuna.meridian.social.place.Places;
import dev.kizuna.meridian.social.rules.Attitude;
import dev.kizuna.meridian.social.rules.Fact;
import dev.kizuna.meridian.social.rules.TalkRules;
import dev.kizuna.meridian.social.rules.WayRules;
import dev.kizuna.meridian.social.talk.Talk;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.AbstractVillager;

/** 搭话窗里各件事的登记表。 */
public final class SocialActs {
    /** 告辞：人人都有，永远排在最后。 */
    public static final Identifier LEAVE = SocialMod.id("leave");
    private static final Map<Identifier, SocialAct> ACTS = new ConcurrentHashMap<>();

    private SocialActs() { }

    public static void register(SocialAct act) {
        if (ACTS.putIfAbsent(act.id(), act) != null) {
            throw new IllegalStateException("这件事登记过了：" + act.id());
        }
    }

    public static Optional<SocialAct> get(Identifier id) {
        return Optional.ofNullable(ACTS.get(id));
    }

    /** 这场搭话此刻列出来的事：人物登记里点了名、登记表里有、他此刻也肯做的，末尾加告辞。 */
    public static List<Identifier> offered(Talk talk) {
        List<Identifier> offered = new ArrayList<>();
        for (Identifier id : talk.person().acts()) {
            SocialAct act = ACTS.get(id);
            if (act != null && !id.equals(LEAVE) && act.offered(talk)) {
                offered.add(id);
            }
        }
        offered.add(LEAVE);
        return offered;
    }

    /** 交易：配了铜钱货单的人开货币仓的交易窗，搭话窗留着、人也留着。 */
    public static final Identifier TRADE = SocialMod.id("trade");
    /** 换货：有原版交易表的人（村民、流浪商人）开原版的交易界面，搭话到此为止。 */
    public static final Identifier BARTER = SocialMod.id("barter");

    /** 问路：他指一处离得最近、还没说过的地方（脚边有路的，先说路通到哪）；提防着的不肯说。 */
    public static final Identifier ASK_WAY = SocialMod.id("ask_way");
    /** 指路的手势族，后接 {@link WayRules.Side} 的键。 */
    private static final String POINT = "social_point_";

    /** 他有铜钱货单，对这名玩家也肯卖：右键直接开交易窗。 */
    public static boolean sells(Person person, Attitude attitude) {
        return attitude.obliging() && person.shop().isPresent() && person.acts().contains(TRADE);
    }

    /** 他手上有原版的交易，此刻也肯换。 */
    public static boolean barters(Person person, Attitude attitude, Mob mob) {
        return attitude.obliging() && person.acts().contains(BARTER) && mob instanceof AbstractVillager merchant
                && !merchant.isTrading() && !merchant.getOffers().isEmpty();
    }

    /** 不经搭话窗，直接开他的交易窗；没开成返回 false。 */
    public static boolean shop(Talk talk, String gesture) {
        try {
            Shops.open(talk, talk.person().shop().orElseThrow(), gesture);
            return true;
        } catch (TradeRejected away) {
            return false;
        }
    }

    public static void registerBuiltIn() {
        register(new SocialAct() {
            @Override
            public Identifier id() {
                return ASK_WAY;
            }

            @Override
            public void perform(Talk talk) {
                if (talk.attitude() == Attitude.WARY) {
                    talk.say(Fact.WAY_REFUSED);
                    return;
                }
                Mob mob = talk.mob();
                List<Place> places = Places.known((ServerLevel) mob.level(), mob.blockPosition());
                List<Double> distances = places.stream().map(place -> Math.sqrt(place.at().distSqr(mob.blockPosition()))).toList();
                var next = WayRules.next(distances, index -> talk.told(places.get(index).key()));
                if (next.isEmpty()) {
                    talk.say(Fact.WAY_UNKNOWN);
                    return;
                }
                Place place = places.get(next.getAsInt());
                talk.tell(place.key());
                double dx = place.at().getX() + 0.5 - mob.getX();
                double dz = place.at().getZ() + 0.5 - mob.getZ();
                Component line = talk.line(Fact.WAY_KNOWN,
                        Component.translatable("social.way.reach." + WayRules.reach(distances.get(next.getAsInt()), place.byRoad()).key()),
                        place.name(), Component.translatable("social.way.bearing." + WayRules.bearing(dx, dz).key()));
                talk.say(line, POINT + WayRules.side(mob.yBodyRot, dx, dz).key());
            }
        });
        register(new SocialAct() {
            @Override
            public Identifier id() {
                return TRADE;
            }

            @Override
            public boolean offered(Talk talk) {
                return sells(talk.person(), talk.attitude());
            }

            @Override
            public void perform(Talk talk) {
                Shops.open(talk, talk.person().shop().orElseThrow(), null /* gesture */);
            }
        });
        register(new SocialAct() {
            @Override
            public Identifier id() {
                return BARTER;
            }

            @Override
            public boolean offered(Talk talk) {
                return barters(talk.person(), talk.attitude(), talk.mob());
            }

            @Override
            public void perform(Talk talk) {
                // 原版交易时人自己会站住、看着客人；先把他放开，再照原版的右键走，口碑折扣这些都不绕开。
                ServerPlayer player = talk.player();
                Mob merchant = talk.mob();
                talk.end(TalkRules.End.HANDED);
                merchant.interact(player, InteractionHand.MAIN_HAND, merchant.position());
            }
        });
        register(new SocialAct() {
            @Override
            public Identifier id() {
                return LEAVE;
            }

            @Override
            public boolean offered(Talk talk) {
                return true;
            }

            @Override
            public void perform(Talk talk) {
                talk.end(TalkRules.End.LEFT);
            }
        });
    }
}
