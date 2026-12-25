package dev.kizuna.meridian.social.person;

import com.google.gson.JsonObject;
import dev.kizuna.meridian.social.SocialMod;
import dev.kizuna.meridian.social.rules.Leaning;
import dev.kizuna.meridian.social.rules.Temper;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;

/**
 * 一位（或一类）可以搭话的人：是谁、什么品性和性格、肯做哪些事、怎么说话。
 * 数据包里一份 {@code data/<命名空间>/social/person/<名>.json} 是一位；各仓也可以在代码里登记自带说话方式的人物。
 *
 * @param match 凭什么认出他；为空的不自动认，要宿主调 {@code Social.assign} 指到具体的人身上
 * @param acts  他肯做的事，按窗里从左到右的顺序；「告辞」不用写，永远在
 * @param shop  他的铜钱买卖；没有的为空（有原版交易表的人照样能开原版界面）
 */
public record Person(Identifier id, Optional<Match> match, Leaning leaning, Temper temper, List<Identifier> acts,
                     Voice voice, Optional<Shop> shop) {
    public Person {
        acts = List.copyOf(acts);
    }

    /** 不做铜钱买卖的人。 */
    public Person(Identifier id, Optional<Match> match, Leaning leaning, Temper temper, List<Identifier> acts, Voice voice) {
        this(id, match, leaning, temper, acts, voice, Optional.empty());
    }

    /**
     * 铜钱买卖：卖什么收什么、什么价，照货币仓的货单；货放在他自己的背囊里。
     *
     * @param catalog 货单，货币仓的 {@code data/<命名空间>/merchant_offers/<名>.json}
     * @param stock   备货用的战利品表：每个游戏日头一回开张时把背囊里的货补到表里写的数；宿主自己给他装货的不写
     */
    public record Shop(Identifier catalog, Optional<Identifier> stock) { }

    /**
     * 凭实体种类认人；写了职业的只认这个职业的村民。
     *
     * @param unless 实体标签的开头：身上带着这样开头的标签的人不算（剧情人物、掌柜、访客这些有主的人都带着自家的标签）
     */
    public record Match(EntityType<?> type, Optional<ResourceKey<VillagerProfession>> profession, List<String> unless) {
        public Match {
            unless = List.copyOf(unless);
        }

        boolean fits(Mob mob) {
            if (mob.getType() != type) {
                return false;
            }
            for (String tag : mob.entityTags()) {
                for (String prefix : unless) {
                    if (tag.startsWith(prefix)) {
                        return false;
                    }
                }
            }
            return profession.isEmpty()
                    || mob instanceof Villager villager && villager.getVillagerData().profession().is(profession.get());
        }

        /** 写得越细越优先：指了职业的压过只写种类的。 */
        int weight() {
            return profession.isPresent() ? 1 : 0;
        }
    }

    static Person parse(Identifier id, JsonObject json) {
        Optional<Match> match = Optional.empty();
        if (json.has("match")) {
            JsonObject rule = GsonHelper.getAsJsonObject(json, "match");
            Identifier type = Identifier.parse(GsonHelper.getAsString(rule, "entity_type"));
            EntityType<?> entity = BuiltInRegistries.ENTITY_TYPE.getOptional(type)
                    .orElseThrow(() -> new IllegalArgumentException("没有这种实体：" + type));
            Optional<ResourceKey<VillagerProfession>> profession = Optional.empty();
            if (rule.has("profession")) {
                Identifier job = Identifier.parse(GsonHelper.getAsString(rule, "profession"));
                if (!BuiltInRegistries.VILLAGER_PROFESSION.containsKey(job)) {
                    throw new IllegalArgumentException("没有这个村民职业：" + job);
                }
                profession = Optional.of(ResourceKey.create(Registries.VILLAGER_PROFESSION, job));
            }
            List<String> unless = new ArrayList<>();
            if (rule.has("unless_tagged")) {
                for (var prefix : GsonHelper.getAsJsonArray(rule, "unless_tagged")) {
                    unless.add(GsonHelper.convertToString(prefix, "unless_tagged"));
                }
            }
            match = Optional.of(new Match(entity, profession, unless));
        }
        String leaning = GsonHelper.getAsString(json, "leaning", Leaning.NEUTRAL.key);
        String temper = GsonHelper.getAsString(json, "temper", Temper.PLAIN.key);
        List<Identifier> acts = new ArrayList<>();
        for (var act : GsonHelper.getAsJsonArray(json, "acts")) {
            String name = GsonHelper.convertToString(act, "act");
            // 自带的几件事不用写命名空间。
            acts.add(name.contains(":") ? Identifier.parse(name) : SocialMod.id(name));
        }
        Optional<Shop> shop = Optional.empty();
        if (json.has("shop")) {
            JsonObject goods = GsonHelper.getAsJsonObject(json, "shop");
            shop = Optional.of(new Shop(Identifier.parse(GsonHelper.getAsString(goods, "catalog")),
                    goods.has("stock") ? Optional.of(Identifier.parse(GsonHelper.getAsString(goods, "stock"))) : Optional.empty()));
        }
        return new Person(id, match,
                Leaning.of(leaning).orElseThrow(() -> new IllegalArgumentException("品性写错：" + leaning)),
                Temper.of(temper).orElseThrow(() -> new IllegalArgumentException("性格写错：" + temper)),
                acts, Voice.keyed(GsonHelper.getAsString(json, "lines")), shop);
    }
}
