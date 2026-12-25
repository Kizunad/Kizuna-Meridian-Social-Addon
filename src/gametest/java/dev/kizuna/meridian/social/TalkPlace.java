package dev.kizuna.meridian.social;

import com.google.protobuf.InvalidProtocolBufferException;
import dev.kizuna.playeranimation.network.AnimationPackets;
import dev.kizuna.playeranimation.protocol.pb.PlayerAnimationProtocol.PlayRequest;
import com.mojang.authlib.GameProfile;
import dev.kizuna.meridian.humanoid.fabric.HumanoidSpeech;
import dev.kizuna.meridian.currency.TradeWire;
import dev.kizuna.meridian.social.place.Place;
import dev.kizuna.meridian.social.talk.TalkWire;
import dev.kizuna.meridian.technique.fabric.testing.RecordingConnection;
import dev.kizuna.meridian.technique.fabric.testing.TestPlayers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 一块测试场地：登录进来的假玩家，和放在他跟前的人。 */
final class TalkPlace {
    private static final int NAME = 8;
    private static final float EAST = -90;
    /** Human 每 tick 检查必装的界面通道，缺了就暂停身体；动画库缺了通道会把人断开。搭话的两条也要在，不然不发包。 */
    private static final List<Identifier> CHANNELS = List.of(Identifier.parse("meridian:body_view"),
            Identifier.parse("meridian:gathering_response"), Identifier.parse("meridian:opening_response"),
            Identifier.parse("meridian_progression:event"), Identifier.parse("kizuna_players_animation:play"),
            Identifier.parse("kizuna_players_animation:stop"), TalkWire.State.TYPE.id(), TalkWire.Close.TYPE.id(),
            TalkWire.Hint.TYPE.id(), TalkWire.Aside.TYPE.id(), TradeWire.Open.TYPE.id(), TradeWire.Reply.TYPE.id(), TradeWire.Close.TYPE.id());
    /** 测试连接不在服务端的连接列表里，玩家每 tick 的处理由这里替他调。 */
    private static final List<ServerPlayer> LIVE = new ArrayList<>();
    /** 各场测试添的地方；问路的来历只能登记一次，所以大家共用这一张表，各场只答自己场地里的人。 */
    private static final List<Owned> KNOWN = new CopyOnWriteArrayList<>();
    private static final Map<UUID, List<Component>> HEARD = new HashMap<>();

    static {
        Social.places((level, near) -> KNOWN.stream()
                .filter(owned -> owned.plot().contains(near.getX() + 0.5, near.getY() + 0.5, near.getZ() + 0.5))
                .map(Owned::place).toList());
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            LIVE.removeIf(player -> player.isRemoved() || player.hasDisconnected());
            List.copyOf(LIVE).forEach(ServerPlayer::doTick);
        });
        HumanoidSpeech.SPOKE.register((speaker, player, line) ->
                HEARD.computeIfAbsent(player.getUUID(), id -> new ArrayList<>()).add(line));
    }

    final GameTestHelper test;
    private final List<Visitor> visitors = new ArrayList<>();
    private final List<Mob> mobs = new ArrayList<>();
    private final List<Owned> places = new ArrayList<>();

    /** 一场测试添的一处，连同这场的场地：隔壁场地的人问路听不到它。 */
    private record Owned(AABB plot, Place place) { }

    record Visitor(ServerPlayer player, RecordingConnection connection) {
        /** 他听到过的话，只记语言键。 */
        List<String> heard() {
            return HEARD.getOrDefault(player.getUUID(), List.of()).stream()
                    .map(line -> line.getContents() instanceof TranslatableContents words ? words.getKey() : "").toList();
        }

        /** 发给他的搭话窗状态，按先后。 */
        List<TalkWire.State> states() {
            return payloads(TalkWire.State.class);
        }

        List<TalkWire.Hint> hints() {
            return payloads(TalkWire.Hint.class);
        }

        List<TalkWire.Close> closes() {
            return payloads(TalkWire.Close.class);
        }

        /**
         * 服务端叫他本人播过的动作（动画库的剪辑名），按先后。不算的三种：邻近场地别的玩家广播到他这里的动作；
         * 动画库按原版状态逐 tick 对的进度（假玩家悬空会一直报 jump）；有人开始看得见他时动画库照原请求号补发的那一遍。
         */
        List<String> played() {
            String self = player.getUUID().toString();
            Set<String> seen = new HashSet<>();
            return payloads(AnimationPackets.Payload.class).stream()
                    .filter(payload -> payload.type().equals(AnimationPackets.PLAY))
                    .map(payload -> {
                        try {
                            return AnimationPackets.read(payload, PlayRequest.parser());
                        } catch (InvalidProtocolBufferException broken) {
                            throw new IllegalStateException("动画包读不出来", broken);
                        }
                    })
                    .filter(request -> request.getPlayerUuid().equals(self))
                    .filter(request -> !request.hasNormalizedProgress())
                    .filter(request -> seen.add(request.getRequestId()))
                    .map(PlayRequest::getAnimationId).toList();
        }

        /** 发给他的这一种包，按先后。 */
        <T> List<T> payloads(Class<T> type) {
            return connection.packets().stream().filter(ClientboundCustomPayloadPacket.class::isInstance)
                    .map(packet -> ((ClientboundCustomPayloadPacket) packet).payload())
                    .filter(type::isInstance).map(type::cast).toList();
        }
    }

    TalkPlace(GameTestHelper test) {
        this.test = test;
    }

    /** 让一名玩家站在场地里的这一格上，脸朝东（+X）。 */
    Visitor visitor(int x, int z) {
        ServerLevel level = test.getLevel();
        UUID id = UUID.randomUUID();
        ServerPlayer player = new ServerPlayer(level.getServer(), level,
                new GameProfile(id, "talk_" + id.toString().substring(0, NAME)), ClientInformation.createDefault());
        RecordingConnection connection = new RecordingConnection(CHANNELS);
        TestPlayers.logIn(player, connection);
        player.setGameMode(GameType.SURVIVAL);
        Vec3 feet = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(x, 1, z)));
        player.snapTo(feet.x, feet.y, feet.z, EAST, 0);
        LIVE.add(player);
        Visitor visitor = new Visitor(player, connection);
        visitors.add(visitor);
        return visitor;
    }

    /** 在这一格放一个人。 */
    <T extends Mob> T stand(EntityType<T> type, int x, int z) {
        T mob = type.create(test.getLevel(), EntitySpawnReason.COMMAND);
        mob.setPos(Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(x, 1, z))));
        mob.setPersistenceRequired();
        test.assertTrue(test.getLevel().addFreshEntity(mob), "人没放进场地");
        mobs.add(mob);
        return mob;
    }

    /** 别处生出来的人（货郎走自己的落地入口）也交给场地收场。 */
    <T extends Mob> T adopt(T mob) {
        mob.setPersistenceRequired();
        mobs.add(mob);
        return mob;
    }

    /** 给问路添一处叫得出名字的地方；收场时撤掉。 */
    void known(String name, BlockPos at) {
        own(new Place("test:" + name, Component.literal(name), at));
    }

    /** 给问路添一处顺着路走就到的地方：at 是沿路往那头走出一段的点。 */
    void knownByRoad(String name, BlockPos at) {
        own(new Place("test:road:" + name, Component.literal(name), at, true));
    }

    private void own(Place place) {
        Owned owned = new Owned(test.getBounds().inflate(1), place);
        KNOWN.add(owned);
        places.add(owned);
    }

    void close() {
        KNOWN.removeAll(places);
        for (Visitor visitor : visitors) {
            HEARD.remove(visitor.player().getUUID());
            LIVE.remove(visitor.player());
            visitor.connection().disconnectFromClient();
        }
        mobs.forEach(Mob::discard);
        test.succeed();
    }
}
