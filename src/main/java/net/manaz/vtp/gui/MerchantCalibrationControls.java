package net.manaz.vtp.gui;

import net.manaz.vtp.VtpText;
import net.manaz.vtp.compat.ClientCompat;

import net.manaz.vtp.prediction.CalibrationService;
import net.manaz.vtp.render.VillagerTracker;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.MerchantMenu;

import static net.manaz.vtp.VtpText.tr;

/** One click records one received trade round, including its undiscounted prices. */
public final class MerchantCalibrationControls {
    private final MerchantMenu menu;
    private final VtpButton button;
    private int screenWidth;
    private String status = "";
    private long statusUntil, capturedRevision = -1;
    private boolean calibrated;

    public MerchantCalibrationControls(MerchantMenu menu) {
        this.menu = menu;
        button = new VtpButton(tr("merchant.add"), 0, 0, 132, this::capture);
        tick();
    }
    public VtpButton button() { return button; }

    public void position(int x, int y, int screenWidth) {
        button.setPosition(x, y); this.screenWidth = screenWidth;
    }

    private void capture() {
        var result = CalibrationService.capture(menu);
        calibrated = result.calibrated(); status = result.message();
        capturedRevision = VillagerTracker.observationRevision(VillagerTracker.getMenuVillagerUuid());
        statusUntil = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(10);
        ClientCompat.overlayMessage(Minecraft.getInstance(), VtpText.chatLine(status).copy()
                .withStyle(calibrated ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
        tick();
    }

    public void tick() {
        // Wandering traders and the shops of server plugins open the same screen.
        button.show(VillagerTracker.getMenuVillagerUuid() != null);
        String problem = CalibrationService.captureProblem(menu);
        button.active = problem.isEmpty();
        boolean sameRound = capturedRevision >= 0
                && capturedRevision == VillagerTracker.observationRevision(VillagerTracker.getMenuVillagerUuid());
        button.setMessage(VtpText.text(!sameRound ? "merchant.add" : calibrated ? "merchant.calibrated" : "merchant.added"));
        button.selected(sameRound && calibrated);
        button.setTooltip(Tooltip.create(Component.literal(problem.isEmpty() ? tr("merchant.hint") : problem)));
    }

    public void extract(GuiGraphicsExtractor g, int mx, int my) {
        if (status.isEmpty() || System.nanoTime() >= statusUntil) return;
        int x = 6, width = screenWidth - 12;
        VtpUi.text(g, Minecraft.getInstance().font, status, x, button.getY() + 23, width,
                calibrated ? VtpUi.accentText() : VtpUi.TEXT, mx, my);
    }
}
