package dev.kizuna.meridian.social.client;

import dev.kizuna.inventoryui.client.InventoryUiClient;
import dev.kizuna.meridian.social.SocialMod;
import dev.kizuna.meridian.social.talk.TalkWire;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.EntityHitResult;

/** 准星旁的小图标：盯着的这个人可以搭话。只有图标，没有字。 */
public final class SocialClient implements ClientModInitializer {
    /** 图标名；贴图按界面底座当前的图标风格取，三种风格各一张。 */
    private static final Identifier ICON = SocialMod.id("social_hint");
    private static final int SIZE = 12;
    private static final int TEXELS = 32;
    private static final int OFFSET = 8;
    /** 服务端每 40 刻重发一次；过了一倍半没再收到就收起。 */
    private static final int LINGER = 60;
    private static final int UNTINTED = 0xFFFFFFFF;
    private static int hinted = -1;
    private static long hintedAt;

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(TalkWire.Hint.TYPE, (packet, context) -> {
            hinted = packet.speaker();
            hintedAt = context.client().level == null ? 0 : context.client().level.getGameTime();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> hinted = -1);
        HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, SocialMod.id("talk_hint"),
                (context, delta) -> draw(Minecraft.getInstance(), context));
    }

    /** 此刻要不要画图标：准星正对着刚提示过的那个人。验收也读它。 */
    static boolean showing(Minecraft client) {
        if (hinted < 0 || client.level == null || client.gui.screen() != null) {
            return false;
        }
        if (client.level.getGameTime() - hintedAt > LINGER) {
            return false;
        }
        return client.hitResult instanceof EntityHitResult hit && hit.getEntity().getId() == hinted;
    }

    private static void draw(Minecraft client, GuiGraphicsExtractor context) {
        if (showing(client)) {
            int x = context.guiWidth() / 2 + OFFSET;
            int y = context.guiHeight() / 2 - SIZE - 1;
            context.blit(RenderPipelines.GUI_TEXTURED, InventoryUiClient.runtime().icon(ICON), x, y, 0, 0, SIZE, SIZE, TEXELS, TEXELS, TEXELS, TEXELS,
                    UNTINTED);
        }
    }
}
