package dev.kizuna.meridian.currency.client;

import dev.kizuna.inventoryui.client.ClientModule;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;

/** 交易窗上方的按钮画在哪；和窗口同包，好读实际画出来的点击区域。 */
public final class CounterButtons {
    private CounterButtons() { }

    /** 这个按钮的正中（界面坐标）；窗没开时抛错。 */
    public static double[] centre(Identifier button) {
        var module = FabricLoader.getInstance().getEntrypoints("kizuna_inventory_ui", ClientModule.class).stream()
                .filter(TradeModule.class::isInstance).map(TradeModule.class::cast).findFirst().orElseThrow();
        var area = module.view.target(button.toString()).rect();
        return new double[] {area.x() + area.width() / 2.0, area.y() + area.height() / 2.0};
    }
}
