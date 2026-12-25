package dev.kizuna.meridian.social.client;

import dev.kizuna.meridian.social.talk.TalkWire;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** 客户端这头的一场搭话：只照服务端发来的样子摆，点了哪件事原样报回去。 */
final class TalkSession {
    final UUID id;
    private final Consumer<CustomPacketPayload> send;
    int speaker;
    Component name;
    String attitude;
    List<Component> lines;
    List<Identifier> acts;

    TalkSession(TalkWire.State state, Consumer<CustomPacketPayload> send) {
        id = state.session();
        this.send = send;
        receive(state);
    }

    void receive(TalkWire.State state) {
        speaker = state.speaker();
        name = state.name();
        attitude = state.attitude();
        lines = state.lines();
        acts = state.acts();
    }

    void pick(Identifier act) {
        send.accept(new TalkWire.Pick(id, act));
    }
}
