package dev.kizuna.meridian.social;

import dev.kizuna.meridian.currency.TradeWire;
import dev.kizuna.meridian.inventory.MobInventories;
import dev.kizuna.meridian.peddler.PeddlerVisits;
import dev.kizuna.meridian.social.act.SocialActs;
import dev.kizuna.meridian.social.person.Person;
import dev.kizuna.meridian.social.person.Voice;
import dev.kizuna.meridian.social.rules.Leaning;
import dev.kizuna.meridian.social.rules.TalkRules;
import dev.kizuna.meridian.social.rules.Temper;
import dev.kizuna.meridian.social.talk.Talk;
import dev.kizuna.meridian.social.talk.TalkWire;
import dev.kizuna.meridian.social.talk.Talks;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.phys.AABB;

/** 铜钱买卖右键直接开：货郎、数据里绑了货单的人。钱货怎么结是货币仓的事，这里只看窗开没开、货备没备、人留没留。 */
public final class ShopGameTest {
    private static final Identifier KEEPER = SocialMod.id("test_keeper");
    private static final Identifier CHAT = SocialMod.id("talk");
    private static final int HELD_TICKS = 40;
    private static final Identifier PACK = Identifier.fromNamespaceAndPath("meridian_peddler", "pack");

    static {
        // 借货郎的货单和备货表当一位「绑了货单的人」；只在测试里有这位人物。
        Social.define(new Person(KEEPER, Optional.empty(), Leaning.NEUTRAL, Temper.PLAIN, List.of(SocialActs.TRADE),
                Voice.keyed("social.meridian_social.villager"), Optional.of(new Person.Shop(PACK, Optional.of(PACK)))));
    }

    @GameTest
    public void peddlerKeepsHisOwnRightClickAndIsNotTakenForAPlainTrader(GameTestHelper test) {
        TalkPlace place = new TalkPlace(test);
        TalkPlace.Visitor visitor = place.visitor(2, 2);
        BlockPos spot = test.absolutePos(new BlockPos(3, 1, 2));
        test.assertTrue(PeddlerVisits.arrive(test.getLevel(), spot), "货郎没落下");
        WanderingTrader peddler = place.adopt(test.getLevel().getEntitiesOfClass(WanderingTrader.class, new AABB(spot),
                PeddlerVisits::peddler).getFirst());
        test.assertTrue(Social.person(peddler).isEmpty(), "货郎被当成了寻常的流浪商人");
        // 右键照旧归货郎仓：直接开摊，不经搭话窗。
        UseEntityCallback.EVENT.invoker().interact(visitor.player(), test.getLevel(), InteractionHand.MAIN_HAND, peddler,
                null /* hitResult */);
        test.assertTrue(Talks.of(visitor.player()).isEmpty(), "右键货郎开了搭话窗");
        test.assertTrue(visitor.payloads(TradeWire.Open.class).size() == 1, "右键货郎没开交易窗");
        // 寻常的流浪商人、带着别家标签的村民：前一个能搭话，后一个按种类不认。
        WanderingTrader trader = place.stand(EntityTypes.WANDERING_TRADER, 3, 4);
        test.assertTrue(Social.person(trader).isPresent(), "寻常的流浪商人该能搭话");
        Villager keeper = place.stand(EntityTypes.VILLAGER, 4, 4);
        test.assertTrue(Social.person(keeper).isPresent(), "寻常村民该能搭话");
        keeper.addTag("meridian_merchants.keeper");
        test.assertTrue(Social.person(keeper).isEmpty(), "掌柜被当成了寻常村民");
        Social.assign(keeper, KEEPER);
        test.assertTrue(Social.person(keeper).isPresent(), "指了名的人不该被标签挡掉");
        place.close();
    }

    @GameTest
    public void boundCatalogStocksThePackOnceAndOpensTheStall(GameTestHelper test) {
        TalkPlace place = new TalkPlace(test);
        TalkPlace.Visitor visitor = place.visitor(2, 2);
        Villager keeper = place.stand(EntityTypes.VILLAGER, 3, 2);
        Social.assign(keeper, KEEPER);
        // 他身上原本带着什么不管，只看开张添了多少。
        int before = goods(keeper);
        test.assertTrue(Talks.approach(visitor.player(), keeper), "有货单的人没接右键");
        Talk talk = Talks.of(visitor.player()).orElseThrow();
        int stocked = goods(keeper);
        test.assertTrue(stocked > before, "头一回开张没备货");
        // 卖掉几样，同一天再开张不补；换了一天才补回原数，不多给。
        var pack = MobInventories.open(keeper);
        List<ItemStack> held = pack.snapshot();
        int sold = 0;
        while (sold < held.size() && !(held.get(sold).getCount() >= 2
                && held.get(sold).getItem().builtInRegistryHolder().key().identifier().getNamespace().equals(PACK.getNamespace()))) {
            sold++;
        }
        test.assertTrue(sold < held.size(), "备的货里没有成双的货郎货：" + held);
        test.assertTrue(pack.extract(sold, 2).getCount() == 2, "没取出两件");
        test.assertTrue(visitor.payloads(TradeWire.Open.class).size() == 1, "没开交易窗");
        test.assertTrue(visitor.heard().getLast().startsWith("social.meridian_social.villager.trade.open."),
                "开张没说开张的话：" + visitor.heard());
        Talks.pick(visitor.player(), talk.id(), SocialActs.TRADE);
        test.assertTrue(goods(keeper) == stocked - 2, "同一天又备了一遍货：" + goods(keeper));
        List.copyOf(keeper.entityTags()).stream().filter(tag -> tag.startsWith("meridian_social.stocked=")).forEach(keeper::removeTag);
        keeper.addTag("meridian_social.stocked=-1");
        Talks.pick(visitor.player(), talk.id(), SocialActs.TRADE);
        test.assertTrue(goods(keeper) == stocked, "隔天开张没补回原数：" + goods(keeper) + "，原数 " + stocked);
        talk.end(TalkRules.End.GONE);
        place.close();
    }

    /** 农夫：右键一次就到铜钱交易窗，搭话窗不开；窗上的「搭话」转去问路，从那里再点交易照旧。 */
    @GameTest
    public void oneRightClickOpensTheFarmersStall(GameTestHelper test) {
        TalkPlace place = new TalkPlace(test);
        TalkPlace.Visitor visitor = place.visitor(2, 2);
        Villager farmer = farmer(place, 3, 2);
        test.assertTrue(click(visitor, farmer) == InteractionResult.SUCCESS, "右键农夫没接住");
        TradeWire.Open opened = onlyStall(test, visitor);
        test.assertTrue(!opened.stock().buy().isEmpty(), "农夫的铜钱货单没开出来");
        test.assertTrue(visitor.states().isEmpty(), "直接做买卖却先开了搭话窗");
        test.assertTrue(opened.buttons().stream().map(TradeWire.Button::id).toList().equals(List.of(SocialActs.BARTER, CHAT)),
                "交易窗上该有换货、搭话两个按钮：" + opened.buttons());
        Talk talk = Talks.of(visitor.player()).orElseThrow();
        test.assertTrue(goods(farmer) > 0 && farmer.isNoAi(), "开了交易窗，货没备或人没留住");
        press(visitor, opened, CHAT);
        test.assertTrue(!talk.over() && visitor.states().getLast().acts().equals(
                List.of(SocialActs.ASK_WAY, SocialActs.TRADE, SocialActs.BARTER, SocialActs.LEAVE)),
                "点了搭话，窗里该列问路、交易、换货、告辞");
        // 从搭话窗进交易：搭话窗要先收起，交易窗后开；顺序反了，交易窗落位时会被还开着的搭话窗挤扁。
        Talks.pick(visitor.player(), talk.id(), SocialActs.TRADE);
        List<CustomPacketPayload> sent = visitor.payloads(CustomPacketPayload.class);
        TradeWire.Open again = visitor.payloads(TradeWire.Open.class).getLast();
        int aside = sent.indexOf(new TalkWire.Aside(talk.id()));
        test.assertTrue(aside >= 0 && aside < sent.lastIndexOf(again),
                "「搭话窗先收起」的包没发在开交易窗之前：" + aside + " / " + sent.lastIndexOf(again));
        test.assertTrue(again.buttons().isEmpty() && !talk.over(), "从搭话窗进的交易窗不该再带按钮");
        talk.end(TalkRules.End.GONE);
        place.close();
    }

    /** 交易窗一关，他说句送别，过后放他走；不留一场看不见的搭话。 */
    @GameTest(maxTicks = 200)
    public void closingTheStallLetsHimGo(GameTestHelper test) {
        TalkPlace place = new TalkPlace(test);
        TalkPlace.Visitor visitor = place.visitor(2, 2);
        Villager farmer = farmer(place, 3, 2);
        click(visitor, farmer);
        TradeWire.Open opened = onlyStall(test, visitor);
        test.runAfterDelay(HELD_TICKS, () -> {
            test.assertTrue(Talks.of(visitor.player()).isPresent() && farmer.isNoAi(), "开着交易窗，人却放走了");
            send(visitor, new TradeWire.Close(opened.session()));
            test.succeedWhen(() -> {
                test.assertTrue(Talks.of(visitor.player()).isEmpty(), "关了交易窗，这场还没散");
                test.assertFalse(farmer.isNoAi(), "关了交易窗，人还没放开");
                test.assertTrue(visitor.states().isEmpty(), "关了交易窗又冒出搭话窗");
                test.assertTrue(visitor.heard().getLast().startsWith("social.meridian_social.villager.farewell."),
                        "没说送别的话：" + visitor.heard());
                place.close();
            });
        });
    }

    /** 窗上的「换货」：交易窗关了，进原版交易。 */
    @GameTest
    public void theBarterButtonOpensTheVanillaScreen(GameTestHelper test) {
        TalkPlace place = new TalkPlace(test);
        TalkPlace.Visitor visitor = place.visitor(2, 2);
        Villager farmer = farmer(place, 3, 2);
        click(visitor, farmer);
        press(visitor, onlyStall(test, visitor), SocialActs.BARTER);
        test.assertTrue(Talks.of(visitor.player()).isEmpty() && !farmer.isNoAi(), "转去换货没放开他");
        test.assertTrue(farmer.getTradingPlayer() == visitor.player()
                && visitor.player().containerMenu instanceof MerchantMenu, "没进原版交易");
        visitor.player().closeContainer();
        place.close();
    }

    /** 不该直接交易的：打过他的人、没职业的村民、潜行右键。 */
    @GameTest
    public void grudgesIdlersAndSneakingDoNotOpenAStall(GameTestHelper test) {
        TalkPlace place = new TalkPlace(test);
        TalkPlace.Visitor visitor = place.visitor(2, 2);
        var player = visitor.player();
        Villager farmer = farmer(place, 3, 2);
        player.setShiftKeyDown(true);
        test.assertTrue(click(visitor, farmer) == InteractionResult.PASS, "潜行右键不归这里");
        player.setShiftKeyDown(false);
        farmer.addTag("meridian_social.struck=" + player.getUUID() + "@" + test.getLevel().getGameTime());
        test.assertTrue(click(visitor, farmer) == InteractionResult.SUCCESS, "记着仇的该不理，不该放去原版交易");
        test.assertTrue(Talks.of(player).isEmpty(), "记着仇还肯谈");
        Villager idler = place.stand(EntityTypes.VILLAGER, 3, 3);
        click(visitor, idler);
        test.assertTrue(Talks.of(player).isPresent() && visitor.states().size() == 1, "没职业的村民该开搭话窗");
        test.assertTrue(visitor.payloads(TradeWire.Open.class).isEmpty(), "不该开的交易窗开了");
        Talks.of(player).orElseThrow().end(TalkRules.End.GONE);
        place.close();
    }

    private static Villager farmer(TalkPlace place, int x, int z) {
        Villager farmer = place.stand(EntityTypes.VILLAGER, x, z);
        farmer.setVillagerData(farmer.getVillagerData().withProfession(place.test.getLevel().registryAccess(), VillagerProfession.FARMER));
        farmer.getOffers().add(new MerchantOffer(new ItemCost(Items.WHEAT, 20), new ItemStack(Items.EMERALD), 16, 2, 0.05F));
        place.test.assertTrue(Social.person(farmer).orElseThrow().id().equals(SocialMod.id("farmer")),
                "农夫没认成农夫：" + Social.person(farmer).map(Person::id));
        return farmer;
    }

    private static InteractionResult click(TalkPlace.Visitor visitor, Villager villager) {
        return UseEntityCallback.EVENT.invoker().interact(visitor.player(), visitor.player().level(),
                InteractionHand.MAIN_HAND, villager, null /* hitResult */);
    }

    private static TradeWire.Open onlyStall(GameTestHelper test, TalkPlace.Visitor visitor) {
        List<TradeWire.Open> opened = visitor.payloads(TradeWire.Open.class);
        test.assertTrue(opened.size() == 1, "右键一次该开一个交易窗，开了 " + opened.size());
        return opened.getFirst();
    }

    /** 点窗口上方的按钮，走真实的包。 */
    private static void press(TalkPlace.Visitor visitor, TradeWire.Open window, Identifier button) {
        send(visitor, new TradeWire.Serve(window.session(), button));
    }

    private static void send(TalkPlace.Visitor visitor, CustomPacketPayload packet) {
        new ServerboundCustomPayloadPacket(packet).handle(visitor.player().connection);
    }

    private static int goods(Villager keeper) {
        return MobInventories.open(keeper).snapshot().stream().mapToInt(ItemStack::getCount).sum();
    }
}
