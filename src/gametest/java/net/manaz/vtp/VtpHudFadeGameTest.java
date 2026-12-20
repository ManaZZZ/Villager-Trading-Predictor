package net.manaz.vtp;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.manaz.vtp.gui.*;
import net.manaz.vtp.render.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/** Fixed opacity samples let screenshot checks catch opaque icons or alpha leaking into other draws. */
final class VtpHudFadeGameTest {
    /** How far the four icons in a row differ from the plain background, at GUI scale 2. */
    private static long strength(java.awt.image.BufferedImage image, int column, int y) {
        int w = (image.getWidth() / 2 - 48) / 3, left = 12 + column * (w + 12) + 8;
        long sum = 0;
        for (int i = 0; i < 4; i++) for (int px = 0; px < 32; px++) for (int py = 0; py < 32; py++) {
            int color = image.getRGB((left + i * 22) * 2 + px, y * 2 + py);
            for (int shift = 0; shift < 24; shift += 8) sum += Math.abs((color >> shift & 255) - (0x203040 >> shift & 255));
        }
        return sum;
    }
    /** The hook behind the fade is optional, so nothing else would notice that it stopped working. */
    private static void checkFade(java.nio.file.Path screenshot) {
        try {
            var image = javax.imageio.ImageIO.read(screenshot.toFile());
            long full = strength(image, 0, 120), half = strength(image, 1, 120), hidden = strength(image, 2, 120);
            double ratio = (double) half / full;
            if (full == 0 || ratio < 0.4 || ratio > 0.6 || hidden != 0) throw new AssertionError("HUD icons do not fade: " + full + " / " + half + " / " + hidden);
            for (int column = 0; column < 3; column++) if (strength(image, column, 160) != full)
                throw new AssertionError("The fade leaked into ordinary items in column " + column);
            VillagerTradingPredictor.LOGGER.info("[VTP HUD FADE TEST] PASS: half-faded icons show {} of their strength", ratio);
        } catch (java.io.IOException e) { throw new AssertionError(e); }
    }

    static void run(ClientGameTestContext context) {
        context.runOnClient(mc -> {
            mc.getWindow().setWindowed(1280, 720); mc.options.guiScale().set(2); mc.resizeGui();
        });
        context.setScreen(() -> new VtpScreenBase(Component.literal("HUD fade verification")) {
            @Override protected void extractScreen(GuiGraphicsExtractor g, int mx, int my, float delta) {
                g.fill(0, 0, width, height, 0xFF203040);
                var view = HudView.current();
                if (view == null) throw new AssertionError("No HUD view for fade verification");
                int w = (width - 48) / 3;
                var icons = new net.minecraft.world.item.Item[]{Items.ENCHANTED_BOOK, Items.EMERALD, Items.LECTERN, Items.EXPERIENCE_BOTTLE};
                for (int column = 0; column < 3; column++) {
                    int x = 12 + column * (w + 12);
                    float alpha = column == 0 ? 1 : column == 1 ? 0.5f : 0;
                    g.text(font, new String[]{"Full opacity", "Half opacity", "Hidden"}[column], x, 16, VtpUi.TEXT);
                    VillagerHudRenderer.renderTarget(g, font, view, x, 40, w, alpha);
                    for (int i = 0; i < icons.length; i++) {
                        HudItems.render(g, VtpIcons.of(icons[i]), x + 8 + i * 22, 120, alpha);
                        g.item(VtpIcons.of(icons[i]), x + 8 + i * 22, 160);
                    }
                }
                g.text(font, "Bottom row: ordinary item draws stay opaque", 12, 190, VtpUi.TEXT);
                g.text(font, "125% size, half opacity", 12, 216, VtpUi.TEXT);
                g.pose().pushMatrix();
                g.pose().translate(12, 236);
                g.pose().scale(1.25f, 1.25f);
                for (int i = 0; i < icons.length; i++)
                    HudItems.render(g, VtpIcons.of(icons[i]), i * 22, 0, 0.5f);
                g.pose().popMatrix();
            }
            @Override public boolean isPauseScreen() { return false; }
        });
        context.waitTicks(3);
        checkFade(context.takeScreenshot("hud-fade-opacity"));
        context.setScreen(() -> null);
        context.waitTicks(6);
    }
}