package net.manaz.vtp.gui;

import net.manaz.vtp.VtpText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.util.Locale;

import static net.manaz.vtp.VtpText.tr;

/** Shared dark tooltip framing and the layout grid the screens inherit from the HUD, in Minecraft GUI coordinates. */
public final class VtpUi {
    public static final int TEXT = 0xFFFFFFFF, MUTED = 0xFFA0A0A0;
    public static final int HUD_TEXT = TEXT, HUD_MUTED = MUTED;
    public static int accent() { return VtpAccent.color(); }
    public static int accentText() { return VtpAccent.text(); }
    public static final int EDGE = 0xFF383838;
    public static final int WARNING = 0xFFFFCC66, INVALID = 0xFFFF7777, DISABLED = 0xFF606060, FAVORITE = 0xFFFFD83D;
    /** The HUD's grid: panel width, inner padding, header height, text row pitch and space between panels. */
    public static final int PANEL = 212, PAD = 8, HEADER = 23, ROW = 16, GAP = 6, CONTROL = 20;
    private VtpUi() {}

    public static void frame(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        panel(g, x, y, w, h, 0.88f);
    }

    /** Same icon, title and emerald column positions as the HUD panels. */
    public static void header(GuiGraphicsExtractor g, Font font, ItemStack icon, String title,
                              int x, int y, int titleWidth, int mx, int my) {
        g.item(icon, x + 7, y + 5);
        text(g, font, title, x + 29, y + 9, titleWidth, TEXT, mx, my);
    }

    public static void emerald(GuiGraphicsExtractor g, Font font, int x, int y, int mx, int my) {
        g.item(VtpIcons.of(Items.EMERALD), x, y);
        if (mx >= x && mx < x + 16 && my >= y && my < y + 16)
            tooltip(g, font, tr("price.base"), mx, my);
    }

    /** Wrapped secondary text; anything past the last line stays available on hover. */
    public static void note(GuiGraphicsExtractor g, Font font, String value, int x, int y, int w, int maxLines,
                            int color, int mx, int my) {
        var lines = font.split(Component.literal(value), w);
        for (int i = 0; i < Math.min(lines.size(), maxLines); i++) g.text(font, lines.get(i), x, y + i * 10, color, true);
        if (lines.size() <= maxLines) return;
        g.text(font, "…", x + font.width(lines.get(maxLines - 1)), y + (maxLines - 1) * 10, color, true);
        if (mx >= x && mx < x + w && my >= y && my < y + maxLines * 10) tooltip(g, font, value, mx, my);
    }

    /** Original pixel frame; no Jade textures or rendering code are bundled. */
    public static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h, float opacity) {
        g.fill(x + 2, y + 1, x + w - 2, y + h - 1, alpha(0xFF131313, opacity));
        g.fill(x + 1, y + 2, x + 2, y + h - 2, alpha(0xFF131313, opacity));
        g.fill(x + w - 2, y + 2, x + w - 1, y + h - 2, alpha(0xFF131313, opacity));
        int top = alpha(EDGE, opacity), bottom = alpha(0xFF242424, opacity);
        g.fill(x + 2, y, x + w - 2, y + 1, top);
        g.fill(x, y + 2, x + 1, y + h - 2, top);
        g.fill(x + 1, y + 1, x + 2, y + 2, top);
        g.fill(x + w - 2, y + 1, x + w - 1, y + 2, top);
        g.fill(x + w - 1, y + 2, x + w, y + h - 2, bottom);
        g.fill(x + 2, y + h - 1, x + w - 2, y + h, bottom);
        g.fill(x + 1, y + h - 2, x + 2, y + h - 1, bottom);
        g.fill(x + w - 2, y + h - 2, x + w - 1, y + h - 1, bottom);
    }

    public static void hud(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        panel(g, x, y, w, h, 0.7f);
    }

    private static final String[] STAR = {
            "    #    ", "   ###   ", "   ###   ", "#########", " ####### ", "  #####  ", " ####### ", " ### ### ", " #     # "};
    private static final String[] STAR_OUTLINE = {
            "    #    ", "   # #   ", "   # #   ", "###   ###", " #     # ", "  #   #  ", " #  #  # ", " ### ### ", " #     # "};
    /** Nine pixels square, drawn rather than typed because fonts disagree about the size of a star. */
    public static void star(GuiGraphicsExtractor g, int x, int y, boolean filled, int color) {
        String[] rows = filled ? STAR : STAR_OUTLINE;
        for (int r = 0; r < rows.length; r++) for (int from = 0; from < 9; from++) {
            if (rows[r].charAt(from) == ' ') continue;
            int to = from;
            while (to < 9 && rows[r].charAt(to) != ' ') to++;
            g.fill(x + from, y + r, x + to, y + r + 1, color);
            from = to;
        }
    }

    public static int alpha(int color, float alpha) {
        return (Math.clamp(Math.round((color >>> 24) * alpha), 0, 255) << 24) | (color & 0xFFFFFF);
    }

    public static String fit(Font font, String value, int width) {
        if (width <= 0) return "";
        if (font.width(value) <= width) return value;
        return font.plainSubstrByWidth(value, Math.max(0, width - font.width("…"))) + "…";
    }

    /** For several enchantments or trades in one row. Those that do not fit are counted, so a level is never shown next to the wrong name. */
    public static String fitEnchantments(Font font, String value, int width) {
        String[] all = value.split(", ");
        if (all.length == 1) return fitBook(font, value, width);
        for (int shown = all.length; shown > 0; shown--) {
            String text = String.join(", ", java.util.Arrays.copyOf(all, shown)) + (shown < all.length ? " +" + (all.length - shown) : "");
            if (font.width(text) <= width) return text;
        }
        String more = " +" + (all.length - 1);
        return fitBook(font, all[0], Math.max(0, width - font.width(more))) + more;
    }
    public static String fitBook(Font font, String value, int width) {
        int space = value.lastIndexOf(' ');
        if (space > 0 && font.width(value) > width && value.substring(space + 1).matches("×?[0-9IVX]+")) {
            String level = value.substring(space);
            return fit(font, value.substring(0, space), width - font.width(level)) + level;
        }
        return fit(font, value, width);
    }

    public static void tooltip(GuiGraphicsExtractor g, Font font, String value, int mx, int my) {
        int width = Math.min(240, Minecraft.getInstance().getWindow().getGuiScaledWidth() - 24);
        g.setTooltipForNextFrame(font, font.split(Component.literal(value), width), mx, my);
    }
    /** An enchantment's own name, such as "Bane of Arthropods", as the rest of the game writes it. */
    public static String enchantment(String id) {
        var level = Minecraft.getInstance().level;
        var key = Identifier.tryParse(id);
        if (level == null || key == null) return name(id);
        return level.registryAccess().lookup(Registries.ENCHANTMENT).flatMap(registry -> registry.get(key))
                .map(holder -> holder.value().description().getString()).orElseGet(() -> name(id));
    }
    /** A profession's own name; its ID may go without a namespace. */
    public static String profession(String id) {
        int colon = id.indexOf(':');
        return VtpText.orElse("entity." + (colon < 0 ? "minecraft" : id.substring(0, colon)) + ".villager." + id.substring(colon + 1), name(id));
    }
    /** The kind of biome a villager comes from, such as "Savanna". Vanilla has no names for these. */
    public static String villagerType(String id) { return VtpText.ownOrElse("biome." + id.substring(id.indexOf(':') + 1), name(id)); }
    public static String name(String id) {
        String path = id.substring(id.lastIndexOf(':') + 1);
        StringBuilder result = new StringBuilder();
        for (String word : path.split("_")) {
            if (word.isEmpty()) continue;
            if (!result.isEmpty()) result.append(' ');
            result.append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
        }
        return result.toString();
    }

    public static void text(GuiGraphicsExtractor g, Font font, String text, int x, int y, int w,
                            int color, int mx, int my) {
        g.text(font, fit(font, text, w), x, y, color, true);
        if (font.width(text) > w && mx >= x && mx < x + w && my >= y && my < y + 10)
            tooltip(g, font, text, mx, my);
    }
}