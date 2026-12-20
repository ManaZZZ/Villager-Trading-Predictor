package net.manaz.vtp.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.narration.*;
import net.minecraft.client.input.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.*;

import static net.manaz.vtp.VtpText.tr;

/** HUD rows that scroll: muted prefix, name, right-aligned price. Sits directly on a panel, without its own box. */
public final class VtpList extends VtpWidgetBase {
    public enum Mark { NONE, SELECTED, MATCH, HEADING, WARNING }

    /** A negative price is not drawn. Removable rows show a cross on hover and accept Delete. {@code group} draws a line above the row.
     * Rows with a {@code star} action start with a star, filled when {@code starred}. A right click runs {@code clear}, or else takes the star away. */
    public record Entry(String prefix, String text, int price, ItemStack icon, List<ItemStack> trade,
                        String tooltip, Mark mark, Runnable action, Runnable remove, String note, boolean group,
                        Runnable star, boolean starred, String starHint, Runnable clear) {
        public static Entry of(String prefix, String text, int price) {
            return new Entry(prefix, text, price, ItemStack.EMPTY, List.of(), "", Mark.NONE, null, null, "", false, null, false, "", null);
        }
        public static Entry text(String text) { return of("", text, -1); }
        public Entry icon(ItemStack value) { return new Entry(prefix, text, price, value, trade, tooltip, mark, action, remove, note, group, star, starred, starHint, clear); }
        /** First cost, optional second cost, result. */
        public Entry trade(ItemStack a, ItemStack b, ItemStack result) {
            return new Entry(prefix, text, price, icon, List.of(a, b, result), tooltip, mark, action, remove, note, group, star, starred, starHint, clear);
        }
        public Entry label(String value) { return new Entry(prefix, value, price, icon, trade, tooltip, mark, action, remove, note, group, star, starred, starHint, clear); }
        public Entry tooltip(String value) { return new Entry(prefix, text, price, icon, trade, value, mark, action, remove, note, group, star, starred, starHint, clear); }
        public Entry mark(Mark value) { return new Entry(prefix, text, price, icon, trade, tooltip, value, action, remove, note, group, star, starred, starHint, clear); }
        public Entry action(Runnable value) { return new Entry(prefix, text, price, icon, trade, tooltip, mark, value, remove, note, group, star, starred, starHint, clear); }
        /** Muted text in the price column, for lists whose rows have no price. */
        public Entry note(String value) { return new Entry(prefix, text, price, icon, trade, tooltip, mark, action, remove, value, group, star, starred, starHint, clear); }
        public Entry remove(Runnable value) { return new Entry(prefix, text, price, icon, trade, tooltip, mark, action, value, note, group, star, starred, starHint, clear); }

        public Entry clear(Runnable value) { return new Entry(prefix, text, price, icon, trade, tooltip, mark, action, remove, note, group, star, starred, starHint, value); }
        /** First row of a group that belongs together, such as one villager's trades. */
        public Entry startsGroup() { return new Entry(prefix, text, price, icon, trade, tooltip, mark, action, remove, note, true, star, starred, starHint, clear); }
        /** {@code name} says what the star stands for, which can be more precise than the row. */
        public Entry star(boolean on, String name, Runnable toggle) {
            return new Entry(prefix, text, price, icon, trade, tooltip, mark, action, remove, note, group, toggle, on,
                    tr(on ? "list.unstar" : "list.star", name), clear);
        }

        /** Text about the rows around it, rather than a row of its own. */
        private boolean heading() { return mark == Mark.HEADING || mark == Mark.WARNING; }
        private boolean blank() { return text.equals("—") || text.equals("…"); }
        private String narration() {
            return (prefix.isEmpty() ? "" : prefix + " ") + (blank() ? tr("no_book") : text)
                    + (price >= 0 ? ", " + tr("emeralds", price) : "") + (mark == Mark.MATCH ? ", " + tr("list.tracked") : "") + (starred ? ", " + tr("list.favorite") : "") + (tooltip.isEmpty() ? "" : ". " + tooltip)
                    + (star == null ? "" : ". " + tr("list.press_star", starHint))
                    + (remove == null ? "" : ". " + tr("list.press_delete"));
        }
    }

    private static final int REMOVE_OFFSET = 34, REMOVE_WIDTH = 12, STAR_WIDTH = 14, SEPARATOR = 0x30FFFFFF;
    private final int row;
    private List<Entry> entries = List.of();
    private String empty = "—";
    private int offset, selected = -1, prefixWidth;
    private boolean dragging, quiet;
    private float emphasis = 1;
    private final Map<Integer, VtpMotion.Value> hoverMotion = new HashMap<>();

    public VtpList(int x, int y, int w, int h, String title) { this(x, y, w, h, VtpUi.ROW, title); }
    public VtpList(int x, int y, int w, int h, int rowHeight, String title) {
        super(x, y, w, h, Component.literal(title)); row = rowHeight;
    }
    /** A list placed on a panel's grid, so its text and prices line up with the panel header. */
    public static VtpList inPanel(int panelX, int y, int panelWidth, int h, int rowHeight, String title) {
        return new VtpList(panelX + 3, y, panelWidth - 6, h, rowHeight, title);
    }

    public void entries(List<Entry> values) {
        entries = List.copyOf(values); offset = Math.clamp(offset, 0, maxOffset());
        selected = Math.min(selected, entries.size() - 1);
        hoverMotion.keySet().removeIf(index -> index >= entries.size());
        Font font = Minecraft.getInstance().font;
        int widest = entries.stream().mapToInt(e -> font.width(e.prefix())).max().orElse(0);
        prefixWidth = widest == 0 ? 0 : Math.max(19, widest + 6);
    }
    public void empty(String message) { empty = message; }
    public int offset() { return offset; }
    public void offset(int value) { offset = Math.clamp(value, 0, maxOffset()); }
    public void reveal(int index) {
        if (index < offset) offset(index);
        if (index >= offset + visibleRows()) offset(index - visibleRows() + 1);
    }
    /** Moves the keyboard cursor without running the row. */
    void select(int index) { selected = index; reveal(index); }
    boolean dragging() { return dragging; }
    /** Holds tooltips back while a list appears under a cursor that did not ask for a row yet. */
    void quiet(boolean value) { quiet = value; }
    /** Fades highlights and selection marks, from 0 to 1. */
    void emphasis(float value) { emphasis = value; }
    public int size() { return entries.size(); }
    public List<Entry> rows() { return entries; }
    public int rowHeight() { return row; }
    private int visibleRows() { return Math.max(1, height / row); }
    private int maxOffset() { return Math.max(0, entries.size() - visibleRows()); }
    private int right() { return getX() + width - 7; }
    private boolean overRemove(Entry e, double mx) {
        int x = right() - REMOVE_OFFSET;
        return e.remove() != null && mx >= x && mx < x + REMOVE_WIDTH;
    }
    private int starX() { return getX() + 5 + prefixWidth; }
    private boolean overStar(Entry e, double mx) { return e.star() != null && mx >= starX() - 3 && mx < starX() + STAR_WIDTH - 2; }

    @Override protected void extractWidget(GuiGraphicsExtractor g, int mx, int my, float delta) {
        var font = Minecraft.getInstance().font;
        int x = getX(), y = getY();
        if (entries.isEmpty()) {
            VtpUi.note(g, font, empty, x + 5, y + 4, width - 12, Math.max(1, (height - 4) / 10), VtpUi.MUTED, mx, my);
            return;
        }
        g.enableScissor(x, y, x + width, y + height);
        for (int r = 0; r < visibleRows() && offset + r < entries.size(); r++) {
            int index = offset + r;
            boolean hovered = isHovered() && mx < x + width - 6 && my >= y + r * row && my < y + (r + 1) * row;
            // The panel's header already separates the first visible row.
            if (r > 0 && entries.get(index).group()) g.fill(x + 2, y + r * row, x + width - 5, y + r * row + 1, SEPARATOR);
            extractRow(g, font, entries.get(index), index, y + r * row, hovered, mx, my);
        }
        g.disableScissor();
        if (maxOffset() > 0) {
            int thumb = thumb(), top = y + (height - thumb) * offset / maxOffset();
            g.fill(x + width - 2, y, x + width, y + height, 0x20FFFFFF);
            g.fill(x + width - 2, top, x + width, top + thumb, dragging ? VtpUi.TEXT : 0xFF808080);
        }
    }

    private void extractRow(GuiGraphicsExtractor g, Font font, Entry e, int index, int y, boolean hovered, int mx, int my) {
        int x = getX(), textX = x + 5, textY = y + (row - 8) / 2, itemY = y + (row - 16) / 2;
        boolean cursor = isFocused() && selected == index;
        // Rows without an action still light up faintly, linking a name to its price across the panel.
        float strength = e.action() != null || e.remove() != null || e.mark() == Mark.SELECTED ? 0.08f : 0.04f;
        float glow = hoverMotion.computeIfAbsent(index, ignored -> new VtpMotion.Value())
                .sample(hovered && !e.heading() || cursor || e.mark() == Mark.SELECTED ? 1 : 0);
        if (glow > 0) g.fill(x, y, x + width - 3, y + row, VtpUi.alpha(0xFFFFFFFF, glow * strength * emphasis));
        if (e.mark() == Mark.SELECTED || e.mark() == Mark.MATCH)
            g.fill(x, y + 1, x + 1, y + row - 2, VtpUi.alpha(VtpUi.accent(), 0.7f * emphasis));

        if (!e.prefix().isEmpty()) g.text(font, e.prefix(), textX, textY, VtpUi.MUTED, true);
        textX += prefixWidth;
        boolean overStar = hovered && overStar(e, mx);
        if (e.star() != null) {
            VtpUi.star(g, textX, y + (row - 9) / 2, e.starred(), e.starred() ? VtpUi.FAVORITE : overStar || cursor ? VtpUi.TEXT : VtpUi.DISABLED);
            textX += STAR_WIDTH;
        }
        if (!e.trade().isEmpty()) {
            // Fixed columns: arrows and results line up whether or not a trade has a second cost.
            extractStack(g, font, e.trade().get(0), textX, itemY, hovered, mx, my);
            extractStack(g, font, e.trade().get(1), textX + 18, itemY, hovered, mx, my);
            g.fill(textX + 38, textY + 3, textX + 45, textY + 5, VtpUi.MUTED);
            for (int a = 0; a < 4; a++) g.fill(textX + 43 + a, textY + a, textX + 44 + a, textY + 8 - a, VtpUi.MUTED);
            extractStack(g, font, e.trade().get(2), textX + 51, itemY, hovered, mx, my);
            textX += 73;
        } else if (!e.icon().isEmpty()) {
            g.item(e.icon(), textX, itemY); textX += 20;
        }

        String price = e.price() < 0 ? e.note() : String.valueOf(e.price());
        int reserved = e.remove() != null ? REMOVE_OFFSET : price.isEmpty() ? 0 : font.width(price) + 6;
        int room = right() - textX - reserved;
        String fitted = e.heading() ? VtpUi.fit(font, e.text(), room) : VtpUi.fitEnchantments(font, e.text(), room);
        int color = e.mark() == Mark.MATCH ? VtpUi.accentText()
                : e.mark() == Mark.WARNING ? VtpUi.WARNING : e.mark() == Mark.HEADING || e.blank() ? VtpUi.MUTED : VtpUi.TEXT;
        g.text(font, fitted, textX, textY, color, true);
        if (!price.isEmpty()) g.text(font, price, right() - font.width(price), textY, VtpUi.MUTED, true);

        boolean overRemove = hovered && overRemove(e, mx);
        if (e.remove() != null && (hovered || cursor))
            g.text(font, "×", right() - REMOVE_OFFSET + 3, textY, overRemove ? VtpUi.INVALID : VtpUi.MUTED, true);
        // Item icons keep their own tooltips; the rest of the row explains the trade.
        if (!hovered || quiet || !e.trade().isEmpty() && mx < textX - 4) return;
        if (overRemove) VtpUi.tooltip(g, font, tr("list.remove"), mx, my);
        else if (overStar) VtpUi.tooltip(g, font, e.starHint(), mx, my);
        else if (!e.tooltip().isEmpty() || !fitted.equals(e.text()))
            VtpUi.tooltip(g, font, e.tooltip().isEmpty() ? e.text() : e.tooltip(), mx, my);
    }
    private static void extractStack(GuiGraphicsExtractor g, Font font, ItemStack stack, int x, int y, boolean hovered, int mx, int my) {
        if (stack.isEmpty()) return;
        g.item(stack, x, y);
        g.itemDecorations(font, stack, x, y);
        if (hovered && mx >= x && mx < x + 16) g.setTooltipForNextFrame(font, stack, mx, my);
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != InputConstants.MOUSE_BUTTON_RIGHT) return super.mouseClicked(event, doubleClick);
        if (!isActive() || !isMouseOver(event.x(), event.y()) || event.x() >= getX() + width - 6) return false;
        int index = offset + (int) (event.y() - getY()) / row;
        if (index < 0 || index >= entries.size() || index >= offset + visibleRows()) return false;
        Entry e = entries.get(index);
        Runnable clear = e.starred() && (e.clear() == null || overStar(e, event.x())) ? e.star() : e.clear();
        if (clear == null) return false;
        // Another row takes this place, so the keyboard cursor does not stay.
        selected = -1;
        playDownSound(Minecraft.getInstance().getSoundManager());
        clear.run();
        return true;
    }
    @Override public void onClick(MouseButtonEvent event, boolean doubleClick) {
        if (event.x() >= getX() + width - 6 && maxOffset() > 0) {
            dragging = true; dragTo(event.y()); return;
        }
        int index = offset + (int) (event.y() - getY()) / row;
        if (index >= 0 && index < entries.size() && index < offset + visibleRows()) {
            selected = index;
            Entry e = entries.get(index);
            if (overRemove(e, event.x())) e.remove().run();
            else if (overStar(e, event.x())) e.star().run();
            else if (e.action() != null) e.action().run();
        }
    }
    private int thumb() { return Math.max(12, height * visibleRows() / entries.size()); }
    private void dragTo(double y) {
        int thumb = thumb();
        offset((int) Math.round((y - getY() - thumb / 2.0) * maxOffset() / Math.max(1, height - thumb)));
    }
    @Override protected void onDrag(MouseButtonEvent event, double dx, double dy) { if (dragging) dragTo(event.y()); }
    @Override public void onRelease(MouseButtonEvent event) { dragging = false; }
    @Override public boolean mouseScrolled(double x, double y, double sx, double sy) {
        if (!isMouseOver(x, y) || sy == 0) return false;
        offset(offset - (int) Math.signum(sy) * 3); return true;
    }
    @Override public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN || key == InputConstants.KEY_PAGEUP || key == InputConstants.KEY_PAGEDOWN
                || key == InputConstants.KEY_HOME || key == InputConstants.KEY_END) {
            if (entries.isEmpty()) return true;
            int step = key == InputConstants.KEY_PAGEUP || key == InputConstants.KEY_PAGEDOWN ? visibleRows() : 1;
            selected = key == InputConstants.KEY_HOME ? 0 : key == InputConstants.KEY_END ? entries.size() - 1
                    : Math.clamp(selected + (key == InputConstants.KEY_UP || key == InputConstants.KEY_PAGEUP ? -step : step), 0, entries.size() - 1);
            reveal(selected);
            return true;
        }
        if (selected < 0 || selected >= entries.size()) return false;
        Entry e = entries.get(selected);
        Runnable action = key == InputConstants.KEY_RETURN || key == InputConstants.KEY_SPACE ? e.action()
                : key == InputConstants.KEY_F ? e.star()
                : key == InputConstants.KEY_DELETE ? e.remove() : null;
        if (action != null) { playDownSound(Minecraft.getInstance().getSoundManager()); action.run(); }
        return action != null || key == InputConstants.KEY_RETURN || key == InputConstants.KEY_SPACE;
    }
    @Override protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
        output.add(NarratedElementType.USAGE, selected >= 0 && selected < entries.size() ? entries.get(selected).narration()
                : entries.isEmpty() ? empty : tr("list.usage"));
    }
}
