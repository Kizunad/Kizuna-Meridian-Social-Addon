package dev.kizuna.meridian.social.client;

import com.mojang.blaze3d.systems.RenderSystem;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/** 录像截帧：在客户端线程把当前画面重画一遍再存图，世界不多走一刻，相邻两帧就是相邻两刻。 */
final class ClientFrames {
    private ClientFrames() { }

    static void capture(Minecraft client, Path path) {
        var renderer = client.gameRenderer;
        var target = renderer.mainRenderTarget();
        renderer.update(DeltaTracker.ONE);
        renderer.extract(DeltaTracker.ONE, true /* renderLevel */);
        renderer.render(DeltaTracker.ONE, true /* renderLevel */);
        RenderSystem.getDevice().createCommandEncoder().submit();
        Screenshot.takeScreenshot(target, image -> {
            try (image) {
                image.writeToFile(path);
            } catch (IOException error) {
                throw new UncheckedIOException(error);
            }
        });
    }
}
