package dev.kizuna.meridian.social.talk;

import dev.kizuna.meridian.social.SocialMod;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** 搭话窗的收发包。窗里有什么全由服务端说了算；客户端只回「点了哪件事」和「关窗了」。 */
public final class TalkWire {
    private TalkWire() { }

    /**
     * 这场搭话此刻的样子，开窗和每次有变化都发整份。
     *
     * @param speaker  他的实体号，客户端用来认准星对着的是不是他
     * @param attitude 态度词的键（{@code Attitude.key}）
     * @param lines    他最近说的几句，旧的在前
     * @param acts     他此刻肯做的事，按从左到右的顺序；按钮上的字和图标客户端按事的名字取
     */
    public record State(UUID session, int speaker, Component name, String attitude, List<Component> lines,
                        List<Identifier> acts) implements CustomPacketPayload {
        public static final Type<State> TYPE = typeId("talk_state");
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, State::session, ByteBufCodecs.VAR_INT, State::speaker,
                ComponentSerialization.STREAM_CODEC, State::name, ByteBufCodecs.STRING_UTF8, State::attitude,
                ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list()), State::lines,
                Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()), State::acts, State::new);

        @Override
        public Type<State> type() {
            return TYPE;
        }
    }

    /** 玩家点了一件事。 */
    public record Pick(UUID session, Identifier act) implements CustomPacketPayload {
        public static final Type<Pick> TYPE = typeId("talk_pick");
        public static final StreamCodec<RegistryFriendlyByteBuf, Pick> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Pick::session, Identifier.STREAM_CODEC, Pick::act, Pick::new);

        @Override
        public Type<Pick> type() {
            return TYPE;
        }
    }

    /** 这场搭话完了：服务端发来是收场，客户端发去是玩家自己关了窗。 */
    public record Close(UUID session) implements CustomPacketPayload {
        public static final Type<Close> TYPE = typeId("talk_close");
        public static final StreamCodec<RegistryFriendlyByteBuf, Close> CODEC =
                UUIDUtil.STREAM_CODEC.map(Close::new, Close::session).cast();

        @Override
        public Type<Close> type() {
            return TYPE;
        }
    }

    /**
     * 他要领玩家看别的窗了（交易窗这类）：搭话窗先收起，那个窗关了自己回来，这场搭话不断。
     * 服务端先发这个包再开那个窗，客户端收到时那个窗还没落位。
     */
    public record Aside(UUID session) implements CustomPacketPayload {
        public static final Type<Aside> TYPE = typeId("talk_aside");
        public static final StreamCodec<RegistryFriendlyByteBuf, Aside> CODEC =
                UUIDUtil.STREAM_CODEC.map(Aside::new, Aside::session).cast();

        @Override
        public Type<Aside> type() {
            return TYPE;
        }
    }

    /**
     * 玩家盯着的这个人可以搭话：客户端在准星旁出一个小图标。盯着的时候隔一会儿重发一次，不再发了图标自己消。
     *
     * @param speaker 他的实体号
     */
    public record Hint(int speaker) implements CustomPacketPayload {
        public static final Type<Hint> TYPE = typeId("talk_hint");
        public static final StreamCodec<RegistryFriendlyByteBuf, Hint> CODEC =
                ByteBufCodecs.VAR_INT.map(Hint::new, Hint::speaker).cast();

        @Override
        public Type<Hint> type() {
            return TYPE;
        }
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> typeId(String path) {
        return new CustomPacketPayload.Type<>(SocialMod.id(path));
    }
}
