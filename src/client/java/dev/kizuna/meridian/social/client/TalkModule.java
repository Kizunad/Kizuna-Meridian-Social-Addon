package dev.kizuna.meridian.social.client;

import dev.kizuna.inventoryui.client.ClientBindings;
import dev.kizuna.inventoryui.client.ClientModule;
import dev.kizuna.inventoryui.client.ClientRuntime;
import dev.kizuna.inventoryui.client.InventoryUiClient;
import dev.kizuna.inventoryui.registry.FrameworkCatalog;
import dev.kizuna.inventoryui.window.UiWindowDefinition;
import dev.kizuna.inventoryui.window.UiWindowManager;
import dev.kizuna.meridian.social.talk.TalkWire;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** 搭话窗接进背包界面底座：和交易窗一样是工位窗口，新旧两版界面共用这一份。 */
public final class TalkModule implements ClientModule {
    static final String FEATURE = "meridian_social:talk";
    private static final String WINDOW = "meridian_social:talk_window";
    /** 定义里的外框只是下限：窗一开就按内容要大小（{@link TalkWindow#wanted}），话短窗就小。 */
    private static final int MIN_WIDTH = 120;
    private static final int MIN_HEIGHT = 56;
    /** 没被玩家挪过的窗，下沿离屏幕下沿这么高：窗落在画面下三分之一，人的脸、手上的动作和头顶的气泡都露在外面。 */
    private static final int FOOT = 10;
    private TalkSession active;
    TalkWindow view;
    private Screen host;
    private UiWindowManager.WindowKey window;
    private UiWindowManager.WindowState frame;
    /** 上一回由这里摆下的外框；和眼下的不一样，就是玩家自己拖过了。 */
    private UiWindowManager.Rect placed;
    /** 玩家把窗拖到过的地方（下沿正中）：这次进游戏期间以后的搭话都从这里往上长。没拖过为 null，用屏幕下沿正中。 */
    private int[] spot;
    /** 工作区是为这场搭话才打开的：谈完没有别的工位窗口开着，就连工作区一起收起，玩家直接回到世界里。 */
    private boolean ownWorkspace;
    private Screen closing;
    /** 眼下开着的这一个搭话窗的凭据：收起时作废，那个窗关掉的清理就不会被当成玩家关窗收场。 */
    private Object ticket;
    /** 搭话窗收起着，给他领玩家看的那个窗（交易窗）让地方；那个窗关了再回来。 */
    private boolean aside;
    /** 收起以后见过那个窗开着没有。 */
    private boolean guestSeen;
    /** 收起以后那个窗还没到的刻数。 */
    private int guestLate;
    /** 那个窗这么多刻还没到（服务端没开成），搭话窗自己回来。 */
    private static final int GUEST_WAIT = 40;

    @Override
    public FrameworkCatalog.Module definition() {
        var size = new UiWindowDefinition(WINDOW, WINDOW, MIN_WIDTH, MIN_HEIGHT, MIN_WIDTH, MIN_HEIGHT,
                Set.of(UiWindowDefinition.Capability.STATION));
        var talk = new FrameworkCatalog.Window(size, FrameworkCatalog.InstancePolicy.BY_OBJECT);
        var feature = new FrameworkCatalog.Feature(FEATURE, "搭话", "工位", "meridian_social:talk",
                WINDOW, false /* visibleInMenu */);
        return FrameworkCatalog.Module.of("meridian_social:talk", Set.of("kiui:core"), talk, feature);
    }

    @Override
    public void register(ClientBindings bindings) {
        bindings.featureAccess(FEATURE, () -> active != null);
        bindings.window(WINDOW, (runtime, state) -> {
            var session = active;
            var opened = ticket;
            state.scope().addCleanup(() -> released(session, opened));
            view = new TalkWindow(session, runtime);
            return view;
        });
        ClientPlayNetworking.registerGlobalReceiver(TalkWire.State.TYPE, (packet, context) -> receive(packet));
        ClientPlayNetworking.registerGlobalReceiver(TalkWire.Close.TYPE, (packet, context) -> dismiss(packet.session()));
        ClientPlayNetworking.registerGlobalReceiver(TalkWire.Aside.TYPE, (packet, context) -> aside(packet.session()));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            // 界面被别的屏顶掉、或整个关了：这场搭话就算玩家自己走开了。
            if (active != null && client.gui.screen() != host) {
                dismiss(active.id);
            }
            if (active != null && aside) {
                if (!noStationOpen()) {
                    guestSeen = true;
                } else if (guestSeen || ++guestLate > GUEST_WAIT) {
                    aside = false;
                    raise();
                }
            }
            if (active != null && placed != null && !placed.equals(frame.bounds())) {
                var moved = frame.bounds();
                spot = new int[] {moved.x() + moved.width() / 2, moved.y() + moved.height()};
                placed = moved;
            }
            if (closing != null) {
                // 关窗那一刻还在界面自己的清理里，收工作区放到这一刻的末尾做。
                if (client.gui.screen() == closing && noStationOpen()) {
                    client.gui.setScreen(null);
                }
                closing = null;
            }
        });
    }

    /** 此刻开着的那场搭话；没有为 null。验收和准星提示读它。 */
    TalkSession active() {
        return active;
    }

    /** 搭话窗此刻的外框；没开、收起着为 null。验收读它。 */
    UiWindowManager.Rect bounds() {
        return frame == null ? null : frame.bounds();
    }

    private void receive(TalkWire.State packet) {
        var runtime = InventoryUiClient.runtime();
        if (active != null && active.id.equals(packet.session())) {
            active.receive(packet);
            // 收起着就只记下新样子，窗回来时照它摆。
            if (!aside) {
                runtime.open(FEATURE, active.id.toString());
                settle();
            }
            return;
        }
        if (active != null) {
            dismiss(active.id);
        }
        active = new TalkSession(packet, ClientPlayNetworking::send);
        var client = Minecraft.getInstance();
        ownWorkspace = runtime.layer(client.gui.screen()).isEmpty();
        runtime.openWorkspace();
        host = client.gui.screen();
        aside = false;
        raise();
    }

    /** 把这场搭话的窗开出来摆好：头一回开，和收起以后回来，都走这里。 */
    private void raise() {
        ticket = new Object();
        frame = InventoryUiClient.runtime().open(FEATURE, active.id.toString());
        window = frame.key();
        placed = null;
        settle();
    }

    /**
     * 他要领玩家看别的窗（交易窗）：搭话窗先收起，搭话不断。界面底座给后开的窗找落点时把开着的窗当障碍，
     * 640×360 的屏上两个窗摆不下，交易窗会被挤到搭话窗底下只剩一条；所以不等它开，这里先让开。
     */
    private void aside(UUID session) {
        if (active == null || !active.id.equals(session) || window == null) {
            return;
        }
        var gone = window;
        ticket = null;
        view = null;
        window = null;
        frame = null;
        placed = null;
        aside = true;
        guestSeen = false;
        guestLate = 0;
        InventoryUiClient.runtime().workspace().windows().close(gone);
    }

    /**
     * 窗按此刻的内容要大小，再像对话框一样靠下居中摆好：他多说一句，窗往上长，下沿不动。
     * 玩家拖过窗以后改用他放的那个位置；玩家自己拉过大小的窗不再跟着内容变，也不挪。
     */
    private void settle() {
        var runtime = InventoryUiClient.runtime();
        var client = Minecraft.getInstance();
        var wanted = TalkWindow.wanted(active, client.font);
        if (!runtime.fitContent(window, wanted.width(), wanted.height())) {
            placed = frame.bounds();
            return;
        }
        var bounds = frame.bounds();
        int middle = spot == null ? client.getWindow().getGuiScaledWidth() / 2 : spot[0];
        int bottom = spot == null ? client.getWindow().getGuiScaledHeight() - FOOT : spot[1];
        runtime.workspace().windows().settleAt(window, new UiWindowManager.Rect(Math.max(0, middle - bounds.width() / 2),
                Math.max(0, bottom - bounds.height()), bounds.width(), bounds.height()));
        placed = frame.bounds();
    }

    private void dismiss(UUID session) {
        if (active == null || !active.id.equals(session)) {
            return;
        }
        if (window == null) {
            // 收起着，没有窗可关：直接收场。
            finish();
        } else {
            InventoryUiClient.runtime().workspace().windows().close(window);
        }
    }

    /** 工作区里再没有工位窗口（交易窗这类）开着。 */
    private static boolean noStationOpen() {
        return InventoryUiClient.runtime().workspace().windows().snapshot().stream().noneMatch(state ->
                !state.closed() && state.definition().supports(UiWindowDefinition.Capability.STATION));
    }

    /** 一个搭话窗关掉了。是眼下开着的那一个，这场搭话就到此为止；收起时关掉的那一个不算。 */
    private void released(TalkSession session, Object opened) {
        if (session == active && opened == ticket) {
            finish();
        }
    }

    private void finish() {
        TalkSession session = active;
        if (ownWorkspace) {
            closing = host;
        }
        forget();
        if (Minecraft.getInstance().getConnection() != null) {
            ClientPlayNetworking.send(new TalkWire.Close(session.id));
        }
    }

    private void forget() {
        active = null;
        view = null;
        host = null;
        window = null;
        frame = null;
        placed = null;
        ticket = null;
        aside = false;
    }

    @Override
    public void disconnected(ClientRuntime runtime) {
        closing = null;
        forget();
    }
}
