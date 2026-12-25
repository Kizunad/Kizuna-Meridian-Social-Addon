package dev.kizuna.meridian.social;

import dev.kizuna.meridian.social.act.SocialActs;
import dev.kizuna.meridian.social.rules.AttitudeRules;
import dev.kizuna.meridian.social.rules.GestureRules;
import dev.kizuna.meridian.social.rules.TalkRules;
import dev.kizuna.meridian.social.talk.Talk;
import dev.kizuna.meridian.social.talk.Talks;
import java.util.Arrays;
import java.util.List;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;

/** 搭话的一场从头到尾：伸手、他站住开口、点告辞或走开或出事、他被放开。 */
public final class TalkGameTest {
    private static final String VOICE = "social.meridian_social.villager.";
    private static final String GESTURE = "kizuna_players_animation_mobs.gesture.";
    private static final int SOON = 5;
    /** 要等手势做完、等他缓过来的几条，给足时限。 */
    private static final int TIMEOUT = 200;
    /** 停服收场会把场上所有搭话一起散掉，单放一批，不和别的测试同时跑。 */
    private static final String SHUTDOWN = "meridian_social_gametest:shutdown";

    @GameTest(maxTicks = TIMEOUT)
    public void reachedVillagerStopsGreetsAndLeavesOnFarewell(GameTestHelper test) {
        TalkPlace place = new TalkPlace(test);
        TalkPlace.Visitor visitor = place.visitor(2, 2);
        Villager villager = place.stand(EntityTypes.VILLAGER, 4, 2);
        test.assertTrue(Talks.approach(visitor.player(), villager), "村民不认搭话");
        Talk talk = Talks.of(visitor.player()).orElseThrow();
        test.assertTrue(talk.mob() == villager && Talks.of(villager).orElseThrow() == talk, "两头记的不是同一场");
        test.assertTrue(villager.isNoAi(), "搭上话了人没站住");
        test.assertTrue(visitor.heard().size() == 1 && visitor.heard().getFirst().startsWith(VOICE + "greet.plain."),
                "招呼不对：" + visitor.heard());
        var state = visitor.states().getLast();
        test.assertTrue(state.session().equals(talk.id()) && state.speaker() == villager.getId(), "窗认错了人");
        test.assertTrue(state.attitude().equals("plain"), "态度是 " + state.attitude());
        test.assertTrue(state.lines().size() == 1, "窗里的话有 " + state.lines().size() + " 句");
        test.assertTrue(state.acts().getLast().equals(SocialActs.LEAVE), "告辞不在最后：" + state.acts());
        test.assertTrue(visitor.played().equals(List.of("social_hail")), "搭上话玩家没抬手招呼：" + visitor.played());
        Talks.pick(visitor.player(), talk.id(), SocialActs.LEAVE);
        test.assertTrue(visitor.played().equals(List.of("social_hail", "social_part")),
                "告辞时玩家没抱拳：" + visitor.played());
        test.assertTrue(talk.over() && Talks.of(visitor.player()).isEmpty() && Talks.of(villager).isEmpty(), "点了告辞没散");
        test.assertTrue(visitor.closes().size() == 1, "没叫客户端关窗");
        test.assertTrue(visitor.heard().getLast().startsWith(VOICE + "farewell."), "走时没说话：" + visitor.heard());
        test.assertTrue(villager.isNoAi(), "告辞的手势还没做完就迈步了");
        test.runAfterDelay(TalkRules.PARTING_TICKS + SOON, () -> {
            test.assertFalse(villager.isNoAi(), "谈完没放人");
            place.close();
        });
    }

    @GameTest(maxTicks = TIMEOUT)
    public void walkingAwayEndsTheTalk(GameTestHelper test) {
        TalkPlace place = new TalkPlace(test);
        // 人在西、玩家在东：玩家再往东走，留在场地里就能拉开够远。
        TalkPlace.Visitor visitor = place.visitor(2, 1);
        Villager villager = place.stand(EntityTypes.VILLAGER, 1, 1);
        Talks.approach(visitor.player(), villager);
        Talk talk = Talks.of(visitor.player()).orElseThrow();
        var feet = visitor.player().position();
        visitor.player().snapTo(feet.x + TalkRules.APART, feet.y, feet.z, 0, 0);
        test.assertTrue(visitor.player().distanceTo(villager) > TalkRules.APART, "场地里没拉开够远");
        test.runAfterDelay(SOON, () -> {
            test.assertTrue(talk.over(), "人走开了还谈着");
            test.assertTrue(visitor.heard().getLast().startsWith(VOICE + "farewell."), "走开时他没说话");
            test.assertTrue(visitor.played().equals(List.of("social_hail")), "自己走开的不该抱拳：" + visitor.played());
            test.runAfterDelay(TalkRules.PARTING_TICKS + SOON, () -> {
                test.assertFalse(villager.isNoAi(), "走开以后没放人");
                place.close();
            });
        });
    }

    @GameTest(maxTicks = TIMEOUT)
    public void strikingHimDropsTheTalkAtOnceAndHeHoldsAGrudge(GameTestHelper test) {
        TalkPlace place = new TalkPlace(test);
        TalkPlace.Visitor visitor = place.visitor(2, 2);
        Villager villager = place.stand(EntityTypes.VILLAGER, 3, 2);
        Talks.approach(visitor.player(), villager);
        Talk talk = Talks.of(visitor.player()).orElseThrow();
        villager.hurtServer(test.getLevel(), test.getLevel().damageSources().playerAttack(visitor.player()), 1);
        test.assertTrue(talk.over(), "挨了打还谈着");
        test.assertFalse(villager.isNoAi(), "挨了打没当场放开，逃不了");
        test.assertFalse(visitor.heard().getLast().contains("farewell"), "挨了打还说告辞的话");
        int heard = visitor.heard().size();
        // 这里只看记仇，不看他往哪逃：按在原地，免得跑出场地被隔壁的测试清掉。
        villager.setNoAi(true);
        villager.setDeltaMovement(0, 0, 0);
        // 缓过来以后再搭话：不开窗，只回一句。
        test.runAfterDelay(120, () -> {
            villager.setNoAi(false);
            test.assertTrue(Talks.approach(visitor.player(), villager), "记仇的人该把这一下接住");
            test.assertTrue(Talks.of(visitor.player()).isEmpty(), "打过他还肯谈");
            test.assertFalse(villager.isNoAi(), "不理人却站住了");
            test.assertTrue(visitor.heard().size() == heard + 1 && visitor.heard().getLast().startsWith(VOICE + "grudge."),
                    "记仇的话不对：" + visitor.heard());
            test.assertTrue(villager.entityTags().stream().anyMatch(tag -> tag.startsWith(GESTURE + GestureRules.REBUFF)),
                    "不理人时没扭头：" + villager.entityTags());
            test.assertTrue(visitor.played().size() == 1, "他不理，玩家不该再抬手：" + visitor.played());
            Talks.approach(visitor.player(), villager);
            test.assertTrue(visitor.heard().size() == heard + 1, "连点两下说了两遍");
            test.assertTrue(AttitudeRules.GRUDGE_TICKS > 0, "记仇没有期限");
            place.close();
        });
    }

    @GameTest
    public void timidVillagerMindsADrawnSword(GameTestHelper test) {
        TalkPlace place = new TalkPlace(test);
        TalkPlace.Visitor visitor = place.visitor(2, 2);
        Villager villager = place.stand(EntityTypes.VILLAGER, 3, 2);
        visitor.player().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        Talks.approach(visitor.player(), villager);
        test.assertTrue(Talks.of(visitor.player()).orElseThrow().attitude().key.equals("wary"),
                "亮着剑态度没变：" + Talks.of(visitor.player()).orElseThrow().attitude());
        test.assertTrue(visitor.heard().getLast().startsWith(VOICE + "armed."), "没提兵器：" + visitor.heard());
        Talks.of(visitor.player()).orElseThrow().end(TalkRules.End.GONE);
        test.assertFalse(villager.isNoAi(), "人没了的收场没当场放开");
        place.close();
    }

    @GameTest(maxTicks = TIMEOUT)
    public void heGreetsByAttitudeAndFinishesHisFarewellBeforeWalkingOn(GameTestHelper test) {
        TalkPlace place = new TalkPlace(test);
        TalkPlace.Visitor visitor = place.visitor(2, 2);
        TalkPlace.Visitor armed = place.visitor(2, 5);
        Villager villager = place.stand(EntityTypes.VILLAGER, 4, 2);
        Villager timid = place.stand(EntityTypes.VILLAGER, 4, 5);
        armed.player().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        Talks.approach(visitor.player(), villager);
        Talks.approach(armed.player(), timid);
        Talk talk = Talks.of(visitor.player()).orElseThrow();
        Talk wary = Talks.of(armed.player()).orElseThrow();
        test.assertTrue(talk.gestured().isEmpty(), "身子还没转过来就起了手势：" + talk.gestured());
        test.assertTrue(armed.played().equals(List.of("social_hail_held")), "拿着剑抬手该用不翻腕的那版：" + armed.played());
        test.runAfterDelay(TalkRules.GESTURE_DELAY + SOON, () -> {
            test.assertTrue(talk.gestured().size() == 1 && List.of(GestureRules.GREET_NOD, GestureRules.GREET_PALM)
                    .contains(talk.gestured().getFirst()), "平常的招呼不对：" + talk.gestured());
            test.assertTrue(wary.gestured().equals(List.of(GestureRules.FLINCH)), "见了剑没往后缩：" + wary.gestured());
            wary.end(TalkRules.End.GONE);
            Talks.pick(visitor.player(), talk.id(), SocialActs.LEAVE);
            String farewell = GestureRules.farewell(talk.attitude(), talk.pick());
            test.runAfterDelay(SOON, () -> {
                test.assertTrue(talk.gestured().size() == 2 && talk.gestured().getLast().equals(farewell),
                        "告辞的手势不对：" + talk.gestured());
                test.assertTrue(villager.isNoAi(), "告辞的手势刚起就放人了");
            });
            // 手势做完就放，不必等满时限；做完之前不放。
            test.runAfterDelay(GestureRules.ticks(farewell) - SOON, () ->
                    test.assertTrue(villager.isNoAi(), "告辞的手势还没做完就迈步了"));
            test.runAfterDelay(TalkRules.PARTING_TICKS + SOON, () -> {
                test.assertFalse(villager.isNoAi(), "到了时限还没放人");
                place.close();
            });
        });
    }

    @GameTest(environment = SHUTDOWN)
    public void oneTalkPerPersonAndPerPlayer(GameTestHelper test) {
        TalkPlace place = new TalkPlace(test);
        TalkPlace.Visitor first = place.visitor(2, 2);
        TalkPlace.Visitor second = place.visitor(2, 3);
        Villager villager = place.stand(EntityTypes.VILLAGER, 3, 2);
        Villager other = place.stand(EntityTypes.VILLAGER, 3, 3);
        Talks.approach(first.player(), villager);
        test.assertTrue(Talks.approach(second.player(), villager), "正谈着的人该把别人这一下接住");
        test.assertTrue(Talks.of(second.player()).isEmpty() && second.heard().isEmpty(), "一个人同时和两名玩家谈");
        Talk old = Talks.of(first.player()).orElseThrow();
        Talks.approach(first.player(), other);
        test.assertTrue(old.over() && Talks.of(first.player()).orElseThrow().mob() == other, "转去和别人谈，旧的没散");
        Talks.clear();
        test.assertFalse(villager.isNoAi() || other.isNoAi(), "停服的收场没放人");
        place.close();
    }

    @GameTest
    public void rightClickOpensButSneakingAndLeadsPass(GameTestHelper test) {
        TalkPlace place = new TalkPlace(test);
        TalkPlace.Visitor visitor = place.visitor(2, 2);
        Villager villager = place.stand(EntityTypes.VILLAGER, 3, 2);
        Villager child = place.stand(EntityTypes.VILLAGER, 3, 3);
        child.setBaby(true);
        Mob cow = place.stand(EntityTypes.COW, 3, 4);
        var player = visitor.player();
        test.assertTrue(click(visitor, child) == InteractionResult.PASS, "小孩不该接搭话");
        test.assertTrue(click(visitor, cow) == InteractionResult.PASS, "牛不该接搭话");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.LEAD));
        test.assertTrue(click(visitor, villager) == InteractionResult.PASS, "拿着拴绳该是用拴绳");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.NAME_TAG));
        test.assertTrue(click(visitor, villager) == InteractionResult.PASS, "拿着命名牌该是用命名牌");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setShiftKeyDown(true);
        test.assertTrue(click(visitor, villager) == InteractionResult.PASS, "潜行右键不归搭话");
        player.setShiftKeyDown(false);
        test.assertTrue(Talks.of(player).isEmpty(), "放行的几下里开了窗");
        test.assertTrue(click(visitor, villager) == InteractionResult.SUCCESS, "右键没接住");
        test.assertTrue(Talks.of(player).isPresent(), "右键没开窗");
        test.assertTrue(List.of(villager.entityTags().toArray()).contains("meridian_social.held"), "没打留人的记号");
        Talks.of(player).orElseThrow().end(TalkRules.End.GONE);
        place.close();
    }

    @GameTest
    public void barterHandsAVillagerWithOffersToTheVanillaScreen(GameTestHelper test) {
        TalkPlace place = new TalkPlace(test);
        TalkPlace.Visitor visitor = place.visitor(2, 2);
        Villager idler = place.stand(EntityTypes.VILLAGER, 3, 2);
        Talks.approach(visitor.player(), idler);
        test.assertFalse(visitor.states().getLast().acts().contains(SocialActs.BARTER), "没有货的村民也列了换货");
        Talks.of(visitor.player()).orElseThrow().end(TalkRules.End.GONE);
        Villager farmer = place.stand(EntityTypes.VILLAGER, 3, 3);
        farmer.getOffers().add(new MerchantOffer(new ItemCost(Items.WHEAT, 20), new ItemStack(Items.EMERALD), 16, 2, 0.05F));
        Talks.approach(visitor.player(), farmer);
        Talk talk = Talks.of(visitor.player()).orElseThrow();
        test.assertTrue(visitor.states().getLast().acts().equals(List.of(SocialActs.ASK_WAY, SocialActs.BARTER, SocialActs.LEAVE)),
                "有货的村民该列问路、换货和告辞：" + visitor.states().getLast().acts());
        int heard = visitor.heard().size();
        Talks.pick(visitor.player(), talk.id(), SocialActs.BARTER);
        test.assertTrue(talk.over() && visitor.closes().size() == 2, "转去换货时搭话窗没关");
        test.assertTrue(visitor.heard().size() == heard, "转去换货不该说告辞的话：" + visitor.heard());
        test.assertFalse(farmer.isNoAi(), "转去换货没放开他");
        test.assertTrue(farmer.getTradingPlayer() == visitor.player(), "没进原版交易");
        test.assertTrue(visitor.player().containerMenu instanceof MerchantMenu, "原版交易界面没开");
        // 交易着的人不再接搭话。
        test.assertTrue(Talks.approach(visitor.player(), farmer) && Talks.of(visitor.player()).isEmpty(), "交易着又开了搭话");
        visitor.player().closeContainer();
        place.close();
    }

    @GameTest
    public void askedTheWayHeNamesTheNearestPlaceThenTheNext(GameTestHelper test) {
        TalkPlace place = new TalkPlace(test);
        TalkPlace.Visitor visitor = place.visitor(2, 2);
        Villager villager = place.stand(EntityTypes.VILLAGER, 3, 2);
        BlockPos at = villager.blockPosition();
        // 脚下一处不算；东边六十格一处最近；北边三百格一处其次。
        place.known("underfoot", at.offset(5, 0, 0));
        place.known("east_inn", at.offset(60, 0, 4));
        place.known("north_ford", at.offset(-20, 0, -300));
        Talks.approach(visitor.player(), villager);
        Talk talk = Talks.of(visitor.player()).orElseThrow();
        Talks.pick(visitor.player(), talk.id(), SocialActs.ASK_WAY);
        TranslatableContents first = way(test, visitor);
        test.assertTrue(args(first).equals(List.of("social.way.reach.near", "east_inn", "social.way.bearing.east")),
                "头一回指得不对：" + args(first));
        test.assertTrue(talk.told("test:east_inn") && !talk.over(), "指过的没记下，或者问一句就散了");
        Talks.pick(visitor.player(), talk.id(), SocialActs.ASK_WAY);
        TranslatableContents second = way(test, visitor);
        test.assertFalse(args(second).get(1).equals("east_inn") || args(second).get(1).equals("underfoot"),
                "第二回又指了说过的或脚下的：" + args(second));
        talk.end(TalkRules.End.GONE);
        place.close();
    }

    @GameTest
    public void askedTheWayHePointsAlongTheRoadAndNamesAPlaceOnce(GameTestHelper test) {
        TalkPlace place = new TalkPlace(test);
        TalkPlace.Visitor visitor = place.visitor(2, 2);
        Villager villager = place.stand(EntityTypes.VILLAGER, 3, 2);
        BlockPos at = villager.blockPosition();
        // 同一个渡口两个来历都叫得出：直着看在北边五十格，脚边的路往西通过去。有路的那一处算数，只说一回。
        place.known("river_ford", at.offset(0, 0, -50));
        place.knownByRoad("river_ford", at.offset(-90, 0, 6));
        Talks.approach(visitor.player(), villager);
        Talk talk = Talks.of(visitor.player()).orElseThrow();
        Talks.pick(visitor.player(), talk.id(), SocialActs.ASK_WAY);
        TranslatableContents first = way(test, visitor);
        test.assertTrue(args(first).equals(List.of("social.way.reach.road", "river_ford", "social.way.bearing.west")),
                "顺路的那一处指得不对：" + args(first));
        Talks.pick(visitor.player(), talk.id(), SocialActs.ASK_WAY);
        Component again = visitor.states().getLast().lines().getLast();
        test.assertTrue(again.getContents() instanceof TranslatableContents words
                && words.getKey().startsWith("social.meridian_social.villager.way.unknown."), "同一个渡口又指了一回：" + again);
        talk.end(TalkRules.End.GONE);
        place.close();
    }

    /** 窗里最新的一句，得是指路的那类话。 */
    private static TranslatableContents way(GameTestHelper test, TalkPlace.Visitor visitor) {
        Component line = visitor.states().getLast().lines().getLast();
        test.assertTrue(line.getContents() instanceof TranslatableContents words
                && words.getKey().startsWith("social.meridian_social.villager.way.known."), "说的不是指路的话：" + line);
        return (TranslatableContents) line.getContents();
    }

    /** 句子里填的几段：语言键或者字面。 */
    private static List<String> args(TranslatableContents words) {
        return Arrays.stream(words.getArgs()).map(arg -> arg instanceof Component part
                ? part.getContents() instanceof TranslatableContents inner ? inner.getKey() : part.getString()
                : String.valueOf(arg)).toList();
    }

    @GameTest
    public void staleHoldIsReleasedOnLoad(GameTestHelper test) {
        TalkPlace place = new TalkPlace(test);
        Villager villager = place.stand(EntityTypes.VILLAGER, 3, 2);
        // 上回崩溃时正谈着：记号和关掉的 AI 都留在存盘里。
        villager.addTag("meridian_social.held");
        villager.setNoAi(true);
        Talks.loaded(villager);
        test.assertFalse(villager.isNoAi(), "载入时没放开");
        test.assertFalse(villager.entityTags().contains("meridian_social.held"), "记号没摘");
        place.close();
    }

    @GameTest(maxTicks = TIMEOUT)
    public void gazingAtAPersonBringsTheHintAndANod(GameTestHelper test) {
        TalkPlace place = new TalkPlace(test);
        TalkPlace.Visitor visitor = place.visitor(2, 2);
        TalkPlace.Visitor other = place.visitor(2, 5);
        Villager villager = place.stand(EntityTypes.VILLAGER, 4, 2);
        Mob cow = place.stand(EntityTypes.COW, 4, 5);
        // 站着不动，好让玩家一直盯得住。
        villager.setNoAi(true);
        cow.setNoAi(true);
        test.runAfterDelay(TalkRules.NOTICE_TICKS + 2 * SOON, () -> {
            test.assertTrue(!visitor.hints().isEmpty() && visitor.hints().getFirst().speaker() == villager.getId(),
                    "盯着村民没出图标：" + visitor.hints());
            test.assertTrue(villager.getBrain().getMemory(MemoryModuleType.LOOK_TARGET).isPresent(), "他没转头看过来");
            test.assertTrue(other.hints().isEmpty(), "盯着牛也出了图标");
            int sent = visitor.hints().size();
            Talks.approach(visitor.player(), villager);
            test.runAfterDelay(3 * TalkRules.NOTICE_TICKS, () -> {
                test.assertTrue(visitor.hints().size() == sent, "谈着的时候还在发图标");
                Talks.of(visitor.player()).orElseThrow().end(TalkRules.End.GONE);
                place.close();
            });
        });
    }

    private static InteractionResult click(TalkPlace.Visitor visitor, Mob mob) {
        return UseEntityCallback.EVENT.invoker().interact(visitor.player(), visitor.player().level(),
                InteractionHand.MAIN_HAND, mob, null);
    }
}
