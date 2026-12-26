package dev.kizuna.meridian.social;

import dev.kizuna.meridian.human.fabric.HumanControl;
import dev.kizuna.meridian.human.fabric.HumanTechniqueHost;
import dev.kizuna.meridian.social.act.SocialActs;
import dev.kizuna.meridian.social.bridge.PeddlerBridge;
import dev.kizuna.meridian.social.bridge.RoadBridge;
import dev.kizuna.meridian.social.bridge.StoryBridge;
import dev.kizuna.meridian.social.person.Persons;
import dev.kizuna.meridian.social.talk.TalkWire;
import dev.kizuna.meridian.social.talk.Talks;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;

/** 江湖往来：对人按右键，有货的直接开交易，没货的搭话，窗里列着他此刻肯做的事。 */
public final class SocialMod implements ModInitializer {
    public static final String MOD_ID = "meridian_social";
    /** 手里拿着这些东西对人按右键，照旧是用这件东西，不算搭话（拴绳、铁链、刷怪蛋这类）。 */
    public static final TagKey<Item> HAND_PASSES = TagKey.create(Registries.ITEM, id("hand_passes"));
    /**
     * 搭话排在各仓自己的右键处理后面：别的仓接走的右键（货郎开摊、路人、剧情人物、牵绳上铐）照旧归它们，
     * 都不接的才轮到搭话。想让自己的人走搭话窗的仓，在自己的处理里调 {@code Social.approach}。
     */
    private static final Identifier TALK_PHASE = id("talk");
    private static final Map<Class<?>, Boolean> USED_ON_PEOPLE = new ConcurrentHashMap<>();

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.clientboundPlay().register(TalkWire.State.TYPE, TalkWire.State.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(TalkWire.Close.TYPE, TalkWire.Close.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(TalkWire.Hint.TYPE, TalkWire.Hint.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(TalkWire.Aside.TYPE, TalkWire.Aside.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(TalkWire.Pick.TYPE, TalkWire.Pick.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(TalkWire.Close.TYPE, TalkWire.Close.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(TalkWire.Pick.TYPE, (packet, context) ->
                Talks.pick(context.player(), packet.session(), packet.act()));
        ServerPlayNetworking.registerGlobalReceiver(TalkWire.Close.TYPE, (packet, context) ->
                Talks.closed(context.player(), packet.session()));
        SocialActs.registerBuiltIn();
        ServerLifecycleEvents.SERVER_STARTED.register(Persons::load);
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
            if (success) {
                Persons.load(server);
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(Talks::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> Talks.clear());
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> Talks.loaded(entity));
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) ->
                Talks.struck(entity, source.getEntity()));
        UseEntityCallback.EVENT.addPhaseOrdering(Event.DEFAULT_PHASE, TALK_PHASE);
        UseEntityCallback.EVENT.register(TALK_PHASE, (player, level, hand, entity, hit) -> {
            if (level.isClientSide() || !(player instanceof ServerPlayer server) || !(entity instanceof Mob mob)) {
                return InteractionResult.PASS;
            }
            return reach(server, hand, mob);
        });
        StoryBridge.register();
        RoadBridge.register();
        PeddlerBridge.register();
    }

    private static InteractionResult reach(ServerPlayer player, InteractionHand hand, Mob mob) {
        // 潜行右键留给各仓原有的用法（剧情搭话、放人）；拿着对人本来有用的东西，照旧是用东西。
        if (player.isSpectator() || player.isSecondaryUseActive() || usedOnPeople(player.getItemInHand(hand))) {
            return InteractionResult.PASS;
        }
        if (Talks.of(mob).isEmpty() && Persons.of(mob).isEmpty()) {
            return InteractionResult.PASS;
        }
        // 出招当中不许伸手：自己再问一遍，不指望别处的拦截先接住。
        if (HumanControl.controlled(player.getUUID()) || HumanTechniqueHost.blocksUse(player, hand, null)) {
            return InteractionResult.FAIL;
        }
        // 只有原版交易的人不拦：接下来由原版的右键开它自己的交易界面。
        if (hand == InteractionHand.MAIN_HAND && !Talks.approach(player, mob)) {
            return InteractionResult.PASS;
        }
        return InteractionResult.SUCCESS;
    }

    /**
     * 这件东西是不是本来就要对着人用：物品标签里列的，或者它自己写了「对生物使用」的（命名牌、手铐、染料这类）。
     * 26.x 运行时就是官方名，按方法名查得到；每个物品类只查一次。
     */
    private static boolean usedOnPeople(ItemStack held) {
        if (held.isEmpty()) {
            return false;
        }
        if (held.is(HAND_PASSES) || held.getItem() instanceof SpawnEggItem) {
            return true;
        }
        return USED_ON_PEOPLE.computeIfAbsent(held.getItem().getClass(), type -> {
            try {
                return type.getMethod("interactLivingEntity", ItemStack.class, Player.class, LivingEntity.class,
                        InteractionHand.class).getDeclaringClass() != Item.class;
            } catch (NoSuchMethodException gone) {
                return false;
            }
        });
    }
}
