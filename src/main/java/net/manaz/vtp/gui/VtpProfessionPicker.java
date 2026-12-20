package net.manaz.vtp.gui;

import net.manaz.vtp.VtpText;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.narration.*;
import net.minecraft.client.input.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import java.util.List;
import static net.manaz.vtp.gui.VtpMotion.lerp;

import static net.manaz.vtp.VtpText.tr;

/**
 * The chosen villager's icon, which unfolds to the left and down into the list of all of them while hovered.
 * The widget's own bounds stay those of the icon. The screen draws it last and asks it first for input, because
 * the open menu can cover other widgets.
 */
final class VtpProfessionPicker extends VtpWidgetBase {
    static final int SIZE = 26;
    /** Widest menu, the narrowest that still fits every name, and the room kept to the window's edge. */
    private static final int WIDTH = 140, MIN_WIDTH = 120, EDGE = 6;
    /** How far the cursor may slip off the open menu without closing it. */
    private static final int SLACK = 4;
    private static final int MARGIN = 4;
    static final int ROW = 18;
    private final VtpList list = VtpList.inPanel(0, 0, WIDTH, ROW, ROW, tr("picker.list"));
    private final VtpMotion.Glide motion = new VtpMotion.Glide(0.24);
    private ItemStack icon = ItemStack.EMPTY;
    private int chosen, menuX, menuY, menuW, menuH;
    /** Below the icon instead of around it, where the icon has no free space beside the panels. */
    private boolean drop;
    private boolean hovered, pinned, left;

    VtpProfessionPicker() { super(0, 0, SIZE, SIZE, VtpText.text("picker.title")); }

    void entries(List<VtpList.Entry> entries, int index) {
        chosen = index; icon = entries.get(index).icon();
        setMessage(VtpText.text("picker.value", entries.get(index).text()));
        list.entries(entries);
    }
    /** The menu is exactly as tall as its rows, unless the window is too short for them. */
    void place(int x, int y, int h, boolean below, int screenHeight) {
        setPosition(x, y); setSize(SIZE, h);
        drop = below;
        int room = x + SIZE - EDGE, rows = list.size() * ROW + 2 * MARGIN;
        menuW = drop || room < MIN_WIDTH ? WIDTH : Math.min(WIDTH, room);
        menuX = drop ? x : Math.max(EDGE, x + SIZE - menuW);
        menuY = drop ? y + h : y;
        menuH = Math.min(rows, screenHeight - EDGE - menuY);
        list.setPosition(menuX + 3, menuY + MARGIN);
        list.setSize(menuW - 6, menuH - 2 * MARGIN);
        list.offset(list.offset());
    }

    private boolean open() { return hovered || pinned; }
    private boolean overIcon(double mx, double my) { return mx >= getX() && mx < getX() + width && my >= getY() && my < getY() + height; }
    private boolean overMenu(double mx, double my) { return open() && mx >= menuX && mx < menuX + menuW && my >= menuY && my < menuY + menuH; }
    private boolean near(double mx, double my) {
        return open() && (mx >= menuX - SLACK && mx < menuX + menuW + SLACK && my >= menuY - SLACK && my < menuY + menuH + SLACK
                || mx >= getX() - SLACK && mx < getX() + width + SLACK && my >= getY() - SLACK && my < getY() + height + SLACK);
    }
    /** True where the open menu hides the rest of the screen from the mouse. */
    boolean covers(double mx, double my) { return overMenu(mx, my); }
    @Override public boolean isMouseOver(double mx, double my) { return overIcon(mx, my) || overMenu(mx, my); }

    @Override protected void extractWidget(GuiGraphicsExtractor g, int mx, int my, float delta) {
        boolean wasOpen = open();
        hovered = overIcon(mx, my) || near(mx, my) || list.dragging();
        if (open() && !wasOpen) left = false;
        // Both ways the chosen row has to be in view, because the menu unfolds from it and folds back into it.
        if (open() != wasOpen) list.reveal(chosen);
        if (!overIcon(mx, my)) left = true;
        list.quiet(!left);
        float t = motion.sample(open() ? 1 : 0);
        // While closing, the list leaves ahead of its box, so that only the chosen icon is left once the box is small.
        float shown = open() ? 1 : Math.clamp((t - 0.12f) / 0.88f, 0, 1);

        int x = getX(), y = getY();
        if (drop || t == 0) {
            VtpUi.frame(g, x, y, width, height);
            if (open() || isFocused()) g.fill(x + 1, y + 1, x + width - 1, y + height - 1, VtpUi.alpha(0xFFFFFFFF, 0.10f));
            g.item(icon, x + (width - 16) / 2, y + (height - 16) / 2);
        }
        int from = lerp(t, x, menuX), to = lerp(t, x + width, menuX + menuW), end = lerp(t, y + height, menuY + menuH);
        if (t == 0 || end - menuY < 5) return;
        // Over other panels it has to hide them; beside them it looks like one of them.
        VtpUi.panel(g, from, menuY, to - from, end - menuY, drop ? 1 : menuX + menuW > x + width ? 0.88f + 0.12f * shown : 0.88f);
        if (drop) g.enableScissor(from + 1, menuY + 2, to - 1, end - 2);
        else g.enableScissor(from + 1, lerp(shown, y + 5, menuY + 2), lerp(shown, from + 21, to - 1), lerp(shown, y + 21, end - 2));
        list.emphasis(shown);
        int listX = list.getX(), listY = list.getY();
        // Starts with the chosen row where the icon was, so the menu grows out of it.
        // Rounded once as a whole: the icon's own shift is over early, and the rest moves with the menu's edge.
        if (!drop) list.setPosition(Math.round(x + t * (menuX - x) + 3 * Math.min(1, 3 * t)), listY - Math.round((1 - t) * (chosen - list.offset()) * ROW));
        VtpScreenBase.extractWidget(list, g, mx, my, delta);
        list.setPosition(listX, listY);
        g.disableScissor();
    }

    @Override public void onClick(MouseButtonEvent event, boolean doubleClick) {
        if (!open()) { hovered = true; left = false; list.reveal(chosen); return; }
        // The menu opens under the cursor: a click meant for the icon must not choose the row that took its place.
        if (!left && overIcon(event.x(), event.y())) return;
        if (overMenu(event.x(), event.y()) && list.isMouseOver(event.x(), event.y())) list.onClick(event, doubleClick);
    }
    @Override protected void onDrag(MouseButtonEvent event, double dx, double dy) { list.onDrag(event, dx, dy); }
    @Override public void onRelease(MouseButtonEvent event) { list.onRelease(event); }
    @Override public boolean mouseScrolled(double x, double y, double sx, double sy) {
        if (open()) list.mouseScrolled(x, y, sx, sy);
        return open();
    }

    /** Enter opens the menu for the arrow keys; it closes with a choice or when the focus moves on. */
    @Override public boolean keyPressed(KeyEvent event) {
        boolean enter = event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_SPACE;
        if (!pinned) {
            if (enter) { pinned = true; list.setFocused(true); list.select(chosen); }
            return enter;
        }
        boolean used = list.keyPressed(event);
        if (enter) unpin();
        return used;
    }
    private void unpin() { pinned = false; list.setFocused(false); }
    @Override public void setFocused(boolean focused) { super.setFocused(focused); if (!focused) unpin(); }
    /** A mouse click is done when it is done; only Tab leaves the focus here. */
    @Override public boolean shouldTakeFocusAfterInteraction() { return false; }
    @Override protected void updateWidgetNarration(NarrationElementOutput output) {
        if (pinned) { list.updateWidgetNarration(output); return; }
        output.add(NarratedElementType.TITLE, getMessage());
        output.add(NarratedElementType.USAGE, tr("picker.usage"));
    }
}
