package net.manaz.vtp;

import net.manaz.vtp.compat.ClientCompat;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.manaz.vtp.gui.*;
import net.manaz.vtp.render.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.*;
import java.util.*;

final class VtpUiGameTest {
    private static final MouseButtonInfo LEFT = new MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0);
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }

    static void click(Screen screen, String label) {
        var button = screen.children().stream().filter(e -> e instanceof Button)
                .map(e -> (Button) e).filter(b -> b.getMessage().getString().equals(label)).findFirst().orElseThrow();
        check(button.active, "Disabled button: " + label);
        check(screen.mouseClicked(new MouseButtonEvent(button.getX() + button.getWidth() / 2.0,
                button.getY() + 10, LEFT), false), "Button click missed: " + label);
    }

    static void checkLayout(Screen screen, int w, int h) {
        var widgets = screen.children().stream().filter(e -> e instanceof AbstractWidget)
                .map(e -> (AbstractWidget) e).filter(GuiTestCompat::visible).toList();
        for (var widget : widgets) {
            check(widget.getX() >= 0 && widget.getY() >= 0
                    && widget.getX() + widget.getWidth() <= w && widget.getY() + widget.getHeight() <= h,
                    "Widget clipped at " + w + "x" + h + ": " + widget.getMessage().getString());
        }
        for (int i = 0; i < widgets.size(); i++) for (int j = i + 1; j < widgets.size(); j++) {
            var a = widgets.get(i); var b = widgets.get(j);
            boolean overlap = a.getX() < b.getX() + b.getWidth() && a.getX() + a.getWidth() > b.getX()
                    && a.getY() < b.getY() + b.getHeight() && a.getY() + a.getHeight() > b.getY();
            check(!overlap, "Widgets overlap: " + a.getMessage().getString() + " / " + b.getMessage().getString());
        }
    }

    private static final String[] LOCAL_TABS = {"Targets", "Sequence", "Trades", "Settings"};
    static VtpList list(Screen screen, String name) {
        return screen.children().stream().filter(e -> e instanceof VtpList).map(e -> (VtpList) e)
                .filter(e -> e.getMessage().getString().equals(name)).findFirst().orElseThrow();
    }
    private static boolean hasButton(Screen screen, String label) {
        return screen.children().stream().anyMatch(e -> e instanceof Button b && b.getMessage().getString().equals(label));
    }
    private static VtpSettingsScreen remoteScreen() {
        return new VtpSettingsScreen() { @Override protected boolean singleplayer() { return false; } };
    }

    static void run(ClientGameTestContext context) {
        // An earlier run that stopped halfway may have saved other HUD settings.
        context.runOnClient(mc -> { VillagerHudRenderer.setEnabled(true); HudSize.set(HudSize.DEFAULT); VtpAccent.set(VtpAccent.DEFAULT); HudVisibility.configure(HudVisibility.Mode.NEVER, 10, 16); });
        for (int scale : new int[]{1, 2, 3}) {
            context.setScreen(() -> null);
            context.runOnClient(mc -> {
                mc.getWindow().setWindowed(1280, 720);
                mc.options.guiScale().set(scale);
                mc.resizeGui();
            });
            context.waitTicks(15);
            context.takeScreenshot("ui-hud-scale-" + scale);
            context.setScreen(VtpSettingsScreen::new);
            context.waitTicks(2);
            context.runOnClient(mc -> check(!hasButton(ClientCompat.screen(mc), "Calibrate"), "Singleplayer shows an unusable Calibrate tab"));
            for (String tab : LOCAL_TABS) {
                context.runOnClient(mc -> {
                    Screen screen = ClientCompat.screen(mc);
                    boolean active = screen.children().stream().filter(e -> e instanceof Button).map(e -> (Button) e)
                            .anyMatch(b -> b.getMessage().getString().equals(tab) && b.active);
                    if (active) click(screen, tab);
                    checkLayout(screen, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
                });
                context.waitTicks(2);
                context.waitTicks(12);
                if (scale == 2 || scale == 3) context.takeScreenshot("ui-" + tab.toLowerCase(Locale.ROOT) + "-scale-" + scale);
                if (tab.equals("Settings")) VtpCustomizationGameTest.checkDialogs(context, scale);
            }
            context.setScreen(VtpUiGameTest::remoteScreen);
            for (String tab : new String[]{"Targets", "Sequence", "Trades", "Settings", "Calibrate"}) {
                context.runOnClient(mc -> {
                    Screen screen = ClientCompat.screen(mc);
                    if (!tab.equals("Settings") || screen.children().stream().anyMatch(e -> e instanceof Button b
                            && b.getMessage().getString().equals(tab) && b.active)) click(screen, tab);
                    checkLayout(screen, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
                });
            }
            context.waitTicks(2);
            if (scale == 2 || scale == 3) context.takeScreenshot("ui-calibrate-scale-" + scale);
            context.runOnClient(mc -> click(ClientCompat.screen(mc), "Targets"));
            double[] cross = context.computeOnClient(mc -> {
                Screen screen = ClientCompat.screen(mc);
                var enchantments = list(screen, "Enchantments");
                screen.mouseClicked(new MouseButtonEvent(enchantments.getX() + 40, enchantments.getY() + 10 + 3 * enchantments.rowHeight(), LEFT), false);
                checkLayout(screen, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
                var saved = list(screen, "Saved targets");
                return new double[]{(saved.getX() + saved.getWidth() - 35) * scale, (saved.getY() + 8) * scale};
            });
            context.getInput().setCursorPos(cross[0], cross[1]);
            context.waitTicks(12);
            if (scale == 2) context.takeScreenshot("ui-targets-composer");
            context.runOnClient(mc -> click(ClientCompat.screen(mc), "Settings"));
            context.setScreen(() -> null);
        }
        context.runOnClient(mc -> {
            mc.getWindow().setWindowed(640, 480);
            mc.options.guiScale().set(2);
            mc.resizeGui();
        });
        context.waitTicks(15);
        context.setScreen(VtpSettingsScreen::new);
        context.waitTicks(2);
        for (String tab : LOCAL_TABS) {
            context.runOnClient(mc -> {
                click(ClientCompat.screen(mc), tab);
                checkLayout(ClientCompat.screen(mc), mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
            });
        }
        context.takeScreenshot("ui-minimum-size");

        // Exercise the multiplayer calibration controls without connecting to an external server.
        context.setScreen(VtpUiGameTest::remoteScreen);
        context.waitTicks(2);
        context.runOnClient(mc -> {
            checkLayout(ClientCompat.screen(mc), mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
            click(ClientCompat.screen(mc), "Calibrate");
            click(ClientCompat.screen(mc), "Choose enchantment");
        });
        context.waitTicks(2);
        context.takeScreenshot("ui-enchantment-picker");
        context.runOnClient(mc -> {
            Screen screen = ClientCompat.screen(mc);
            checkLayout(screen, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
            EditBox search = screen.children().stream().filter(e -> e instanceof EditBox).map(e -> (EditBox) e).findFirst().orElseThrow();
            search.setValue("mending");
            VtpList list = screen.children().stream().filter(e -> e instanceof VtpList).map(e -> (VtpList) e).findFirst().orElseThrow();
            check(list.size() == 1, "Enchantment search did not filter");
            screen.mouseClicked(new MouseButtonEvent(list.getX() + 12, list.getY() + 10, LEFT), false);
        });
        context.waitTicks(2);
        context.runOnClient(mc -> {
            click(ClientCompat.screen(mc), "Add observation");
            click(ClientCompat.screen(mc), "Add no book");
            check(net.manaz.vtp.prediction.CalibrationListStore.size() == 2, "Calibration composer lost observations");
            checkLayout(ClientCompat.screen(mc), mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
            // Rows remove themselves: Delete on the focused row, or its cross.
            var rounds = list(ClientCompat.screen(mc), "Observed rounds or calibration matches");
            ClientCompat.screen(mc).mouseClicked(new MouseButtonEvent(rounds.getX() + 12, rounds.getY() + 10 + rounds.rowHeight(), LEFT), false);
            check(net.manaz.vtp.prediction.CalibrationListStore.size() == 2, "Selecting a round removed it");
            rounds.keyPressed(GuiTestCompat.key(com.mojang.blaze3d.platform.InputConstants.KEY_DELETE));
            check(rounds.size() == 1 && net.manaz.vtp.prediction.CalibrationListStore.size() == 1
                    && !net.manaz.vtp.prediction.CalibrationListStore.getAll().getFirst().noTrade(), "Delete removed the wrong round");
            click(ClientCompat.screen(mc), "Add no book");
        });
        context.takeScreenshot("ui-calibration-minimum");
        context.runOnClient(mc -> {
            click(ClientCompat.screen(mc), "Targets");
            var screen = ClientCompat.screen(mc);
            var search = screen.children().stream().filter(e -> e instanceof EditBox).map(e -> (EditBox) e)
                    .filter(e -> e.getMessage().getString().equals("Search enchantments")).findFirst().orElseThrow();
            search.setValue("unbreaking");
            var list = list(screen, "Enchantments");
            check(!hasButton(screen, "Add target"), "Target options are shown before choosing an enchantment");
            check(list.size() == 1, "Target search failed");
            screen.mouseClicked(new MouseButtonEvent(list.getX() + 40, list.getY() + 10, LEFT), false);
            click(screen, "Add target");
            check(VillagerHudRenderer.getTargets().stream().anyMatch(t -> t.label().startsWith("Unbreaking")),
                    "GUI target action failed");
            int targets = VillagerHudRenderer.getTargets().size();
            click(screen, "Add target");
            var saved = list(screen, "Saved targets");
            check(saved.size() == targets && VillagerHudRenderer.getTargets().size() == targets, "Duplicate target added");
            double row = saved.getY() + saved.rowHeight() * (targets - 1 - saved.offset()) + 8;
            screen.mouseClicked(new MouseButtonEvent(saved.getX() + saved.getWidth() - 35, row, LEFT), false);
            check(saved.size() == targets - 1 && VillagerHudRenderer.getTargets().stream()
                    .noneMatch(t -> t.label().startsWith("Unbreaking")), "Row cross did not remove its target");
            click(screen, "Add target");
            checkLayout(screen, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
        });
        context.takeScreenshot("ui-targets-minimum");
        context.runOnClient(mc -> click(ClientCompat.screen(mc), "Done"));
        context.waitTicks(2);
        context.runOnClient(mc -> {
            check(ClientCompat.screen(mc) == null, "Done did not close settings");
            check(HudView.current() != null && HudView.current().trades().getFirst().label().equals("Current"),
                    "HUD current label changed");
            check(HudView.current().trades().stream().noneMatch(r -> r.label().equals("+0") || r.label().equals("now")),
                    "HUD still has the flickering numeric current row");
            VillagerTradingPredictor.LOGGER.info("[VTP UI TEST] PASS: all tabs at scales 1/2/3 and 320x240, no clipped or overlapping controls, search/targets/calibration.");
        });
        context.waitTicks(15);
        context.takeScreenshot("ui-hud-minimum");
        VtpCustomizationGameTest.run(context);
    }
}
