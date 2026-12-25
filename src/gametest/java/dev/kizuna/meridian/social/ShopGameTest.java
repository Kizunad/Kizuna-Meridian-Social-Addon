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
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.phys.AABB;

/** 铜钱买卖从搭话窗进：货郎、数据里绑了货单的人。钱货怎么结是货币仓的事，这里只看窗开没开、货备没备、人留没留。 */
public final class ShopGameTest {
    private static final Identifier KEEPER = SocialMod.id("test_keeper");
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
        Talks.approach(visitor.player(), keeper);
        Talk talk = Talks.of(visitor.player()).orElseThrow();
        Talks.pick(visitor.player(), talk.id(), SocialActs.TRADE);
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

    @GameTest
    public void villageFarmerSellsForCopperAndStillBarters(GameTestHelper test) {
        TalkPlace place = new TalkPlace(test);
        TalkPlace.Visitor visitor = place.visitor(2, 2);
        Villager farmer = place.stand(EntityTypes.VILLAGER, 3, 2);
        farmer.setVillagerData(farmer.getVillagerData().withProfession(test.getLevel().registryAccess(), VillagerProfession.FARMER));
        farmer.getOffers().add(new MerchantOffer(new ItemCost(Items.WHEAT, 20), new ItemStack(Items.EMERALD), 16, 2, 0.05F));
        test.assertTrue(Social.person(farmer).orElseThrow().id().equals(SocialMod.id("farmer")),
                "农夫没认成农夫：" + Social.person(farmer).map(Person::id));
        Talks.approach(visitor.player(), farmer);
        Talk talk = Talks.of(visitor.player()).orElseThrow();
        test.assertTrue(visitor.states().getLast().acts().equals(
                List.of(SocialActs.ASK_WAY, SocialActs.TRADE, SocialActs.BARTER, SocialActs.LEAVE)),
                "农夫该列问路、交易、换货、告辞：" + visitor.states().getLast().acts());
        Talks.pick(visitor.player(), talk.id(), SocialActs.TRADE);
        List<TradeWire.Open> opened = visitor.payloads(TradeWire.Open.class);
        test.assertTrue(opened.size() == 1 && !opened.getFirst().stock().buy().isEmpty(), "农夫的铜钱货单没开出来");
        // 搭话窗要先收起，交易窗后开：顺序反了，交易窗落位时会被还开着的搭话窗挤扁。
        List<CustomPacketPayload> sent = visitor.payloads(CustomPacketPayload.class);
        int aside = sent.indexOf(new TalkWire.Aside(talk.id()));
        test.assertTrue(aside >= 0 && aside < sent.indexOf(opened.getFirst()),
                "「搭话窗先收起」的包没发在开交易窗之前：" + aside + " / " + sent.indexOf(opened.getFirst()));
        test.assertTrue(goods(farmer) > 0 && !talk.over() && farmer.isNoAi(), "开了交易窗，货没备或人没留住");
        talk.end(TalkRules.End.GONE);
        place.close();
    }

    private static int goods(Villager keeper) {
        return MobInventories.open(keeper).snapshot().stream().mapToInt(ItemStack::getCount).sum();
    }
}
