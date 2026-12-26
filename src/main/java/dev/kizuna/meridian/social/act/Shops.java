package dev.kizuna.meridian.social.act;

import dev.kizuna.meridian.currency.Stall;
import dev.kizuna.meridian.currency.TradeCounter;
import dev.kizuna.meridian.inventory.MobInventories;
import dev.kizuna.meridian.social.SocialMod;
import dev.kizuna.meridian.social.person.Person;
import dev.kizuna.meridian.social.rules.Fact;
import dev.kizuna.meridian.social.talk.Talk;
import dev.kizuna.meridian.social.talk.Talks;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;

/** 铜钱买卖怎么开张：先看今天备过货没有，再开货币仓的交易窗。钱、货、找零都是货币仓的真账，这里不碰。 */
final class Shops {
    /** 哪一天备过货，随实体存盘，后接游戏日；一天只备一回。 */
    static final String STOCKED_TAG = "meridian_social.stocked=";
    /** 交易窗上方的「搭话」按钮：问路、告辞从那里进。 */
    static final Identifier CHAT = SocialMod.id("talk");
    private static final long DAY = 24000;

    private Shops() { }

    /** @param gesture 开张那句话配的专门手势；空着就从说话手势里轮 */
    static void open(Talk talk, Person.Shop shop, String gesture) {
        Mob merchant = talk.mob();
        if (shop.stock().isPresent()) {
            restock(merchant, shop);
        }
        Component opening = talk.line(Fact.TRADE_OPEN);
        // 搭话还在，人才留在原地；搭话一散（走远、挨打、告辞）摊也跟着收。货币仓每回刷新都来问一遍，正好顺手记一笔「还在理他」。
        Stall stall = new Stall(merchant.getUUID(), shop.catalog(), merchant, (viewer, actor) -> {
            var current = Talks.of(viewer).filter(held -> held == talk && !held.over());
            current.ifPresent(Talk::keep);
            return current.isPresent();
        }).with(new Stall.Counter(buttons(talk), Optional.empty()));
        // 搭话窗先收起再开交易窗：两个窗在小屏上摆不下，后开的会被界面底座挤扁。
        talk.aside();
        TradeCounter.open(talk.player(), stall, opening);
        // 开张的话就是他刚说过的那句就不再说一遍。
        if (talk.lines().isEmpty() || !talk.lines().getLast().equals(opening)) {
            talk.say(opening, gesture);
        }
    }

    /** 直接开的交易窗上带「换货」「搭话」；从搭话窗进来的不带，关了交易窗就回到搭话窗。 */
    private static List<Stall.Service> buttons(Talk talk) {
        List<Stall.Service> buttons = new ArrayList<>();
        if (!talk.shopping()) {
            return buttons;
        }
        if (SocialActs.barters(talk.person(), talk.attitude(), talk.mob())) {
            buttons.add(button(SocialActs.BARTER, player -> SocialActs.get(SocialActs.BARTER)
                    .filter(act -> !talk.over() && act.offered(talk)).ifPresent(act -> act.perform(talk))));
        }
        buttons.add(button(CHAT, player -> talk.chat()));
        return buttons;
    }

    private static Stall.Service button(Identifier id, Consumer<ServerPlayer> action) {
        return new Stall.Service(id, Component.translatable("social.act." + id.toLanguageKey()), action);
    }

    /** 每个游戏日头一回开张时把货补到备货表写的数：卖掉的补回来，没卖的不多给，收来的东西不动。 */
    private static void restock(Mob merchant, Person.Shop shop) {
        ServerLevel level = (ServerLevel) merchant.level();
        // 按世界走过的刻数算天，不看钟面：停了昼夜交替的世界照样补货。
        String today = STOCKED_TAG + level.getGameTime() / DAY;
        if (merchant.entityTags().contains(today)) {
            return;
        }
        List.copyOf(merchant.entityTags()).stream().filter(tag -> tag.startsWith(STOCKED_TAG)).forEach(merchant::removeTag);
        merchant.addTag(today);
        var table = level.getServer().reloadableRegistries()
                .getLootTable(ResourceKey.create(Registries.LOOT_TABLE, shop.stock().get()));
        var params = new LootParams.Builder(level).create(LootContextParamSets.EMPTY);
        var pack = MobInventories.open(merchant);
        Map<Item, Integer> wanted = new LinkedHashMap<>();
        for (ItemStack goods : table.getRandomItems(params, level.getRandom())) {
            wanted.merge(goods.getItem(), goods.getCount(), Integer::sum);
        }
        wanted.forEach((item, count) -> {
            int held = pack.snapshot().stream().filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
            // 背囊装不下的不落在地上，免得一开张脚边掉一地货。
            for (int lacking = count - held; lacking > 0; ) {
                ItemStack lot = new ItemStack(item, Math.min(lacking, item.getDefaultMaxStackSize()));
                lacking -= lot.getCount();
                pack.insert(lot);
            }
        });
    }
}
