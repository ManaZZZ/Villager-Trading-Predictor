package net.manaz.vtp.gui;

import net.manaz.vtp.VtpText;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.narration.*;
import net.minecraft.client.input.*;
import net.minecraft.network.chat.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static net.manaz.vtp.VtpText.tr;

/**
 * Accent presets and Hex by default; the HSV square, hue strip and RGB fields unfold above them, which moves the presets
 * down. Widgets always have their final positions; only the drawing is on its way.
 */
final class VtpColorPicker {
    private static final int[] PRESETS = {0x55FF55, 0x55FFFF, 0x5599FF, 0xAA77FF, 0xFF77AA, 0xFFAA55, 0xFFFF55, 0xFFFFFF};
    /** Translation keys. */
    private static final String[] NAMES = {"green", "cyan", "blue", "purple", "pink", "orange", "yellow", "white"}, CHANNELS = {"red", "green", "blue"};
    private static String name(String color) { return tr("color." + color); }
    private static final int HUE_HEIGHT = 12, SWATCH_HEIGHT = 14, SPACE = 4, RGB_WIDTH = 44;
    /** Presets and the Hex row, the whole compact picker. */
    static final int COMPACT_HEIGHT = SWATCH_HEIGHT + SPACE + VtpUi.CONTROL;
    private int draft = VtpAccent.color();
    private float hue, saturation, brightness;
    private boolean updating;
    private final List<EditBox> rgbBoxes = new ArrayList<>();
    private final EditBox hexBox;

    /** Labels of the RGB fields. */
    private final List<Consumer<GuiGraphicsExtractor>> decorations = new ArrayList<>();
    private final List<AbstractWidget> details = new ArrayList<>(), presets = new ArrayList<>();
    private final int x, w, compactY, detailY, openY, row;

    /** Side of the square that fits a height together with everything below it. */
    static int side(int w, int h) { return Math.min(w - RGB_WIDTH - VtpUi.PAD, h - COMPACT_HEIGHT - HUE_HEIGHT - 2 * SPACE); }
    /** Height of the expanded picker. */
    static int height(int side) { return side + HUE_HEIGHT + 2 * SPACE + COMPACT_HEIGHT; }

    /**
     * @param compactY where the presets are while collapsed
     * @param detailY where the expanded picker starts
     * @param register makes a widget usable; the picker draws its widgets itself
     */
    VtpColorPicker(Font font, int x, int w, int compactY, int detailY, int side, boolean expanded, Consumer<AbstractWidget> register) {
        this.x = x; this.w = w; this.compactY = compactY; this.detailY = detailY;
        openY = detailY + side + HUE_HEIGHT + 2 * SPACE; row = expanded ? openY : compactY;
        readHsv();
        Consumer<AbstractWidget> detail = widget -> { details.add(widget); if (expanded) register.accept(widget); };
        detail.accept(new ColorPlane(x, detailY, side, side, false));
        detail.accept(new ColorPlane(x, detailY + side + SPACE, side, HUE_HEIGHT, true));
        int fieldX = x + side + VtpUi.PAD, fieldWidth = w - side - VtpUi.PAD;
        for (int i = 0; i < CHANNELS.length; i++) addChannel(font, i, fieldX, detailY + i * 33, fieldWidth, detail);
        Consumer<AbstractWidget> add = widget -> { presets.add(widget); register.accept(widget); };
        for (int i = 0; i < PRESETS.length; i++) {
            int start = i * (w + 2) / PRESETS.length, end = (i + 1) * (w + 2) / PRESETS.length - 2;
            add.accept(new Swatch(name(NAMES[i]), 0xFF000000 | PRESETS[i], x + start, row, end - start));
        }
        int hexY = row + SWATCH_HEIGHT + SPACE;
        hexBox = new VtpEditBox(font, x + 14, hexY, w - 14 - 40, VtpUi.CONTROL, VtpText.text("color.hex"));
        hexBox.setMaxLength(7); hexBox.setValue(VtpAccent.hex(draft));
        hexBox.setTooltip(Tooltip.create(VtpText.text("color.hex_hint")));
        hexBox.setResponder(value -> {
            if (updating) return;
            var parsed = VtpAccent.parse(value);
            hexBox.setTextColor(parsed.isPresent() ? VtpUi.TEXT : VtpUi.INVALID);
            if (parsed.isPresent()) { draft = parsed.getAsInt(); readHsv(); sync(hexBox); }
        });
        add.accept(hexBox);
        add.accept(new VtpButton(tr("reset"), x + w - 38, hexY, 38, () -> setDraft(VtpAccent.DEFAULT)).flat(VtpUi.CONTROL));
    }

    private void addChannel(Font font, int channel, int x, int y, int w, Consumer<AbstractWidget> add) {
        int shift = (2 - channel) * 8;
        decorations.add(g -> g.text(font, name(CHANNELS[channel]), x, y, VtpUi.MUTED));
        EditBox box = new VtpEditBox(font, x, y + 10, w, VtpUi.CONTROL, Component.literal(name(CHANNELS[channel])));
        rgbBoxes.add(box);
        box.setMaxLength(3);
        box.setValue(String.valueOf(draft >> shift & 255));
        box.setTooltip(Tooltip.create(VtpText.text("color.channel_hint", name(CHANNELS[channel]))));
        box.setResponder(value -> {
            if (updating) return;
            int amount = value.matches("[0-9]{1,3}") ? Integer.parseInt(value) : -1;
            boolean valid = amount >= 0 && amount <= 255;
            box.setTextColor(valid ? VtpUi.TEXT : VtpUi.INVALID);
            if (valid) {
                draft = draft & ~(255 << shift) | amount << shift;
                readHsv(); sync(box);
            }
        });
        add.accept(box);
    }

    /** @param t how far the picker is open, from 0 to 1
     *  @param from where the expanded part starts at this moment */
    void extract(GuiGraphicsExtractor g, float t, int from, int mx, int my, float delta) {
        int now = VtpMotion.lerp(t, compactY, openY);
        if (now - 2 > from && t > 0) {
            g.enableScissor(x, from, x + w, now - 2);
            g.pose().pushMatrix(); g.pose().translate(0, from - detailY);
            decorations.forEach(d -> d.accept(g));
            for (var widget : details) VtpScreenBase.extractWidget(widget, g, mx, my, delta);
            g.pose().popMatrix();
            g.disableScissor();
        }
        g.pose().pushMatrix(); g.pose().translate(0, now - row);
        int chip = row + SWATCH_HEIGHT + SPACE;
        g.fill(x, chip + 1, x + 12, chip + VtpUi.CONTROL - 1, draft);
        for (var widget : presets) VtpScreenBase.extractWidget(widget, g, mx, my, delta);
        g.pose().popMatrix();
    }
    private void readHsv() {
        float[] hsv = VtpAccent.hsv(draft);
        // Achromatic RGB/hex edits should not discard the hue chosen on the strip.
        if (hsv[1] > 0) hue = hsv[0];
        saturation = hsv[1]; brightness = hsv[2];
    }
    private void setDraft(int color) { draft = color; readHsv(); sync(null); }
    private void sync(EditBox source) {
        updating = true;
        for (int i = 0; i < rgbBoxes.size(); i++) if (rgbBoxes.get(i) != source) {
            rgbBoxes.get(i).setValue(String.valueOf(draft >> ((2 - i) * 8) & 255));
            rgbBoxes.get(i).setTextColor(VtpUi.TEXT);
        }
        if (hexBox != source) {
            hexBox.setValue(VtpAccent.hex(draft)); hexBox.setTextColor(VtpUi.TEXT);
        }
        updating = false; VtpAccent.set(draft);
    }
    private void changed() { draft = VtpAccent.hsv(hue, saturation, brightness); sync(null); }

    private final class ColorPlane extends VtpWidgetBase {
        private final boolean hueOnly;
        ColorPlane(int x, int y, int w, int h, boolean hueOnly) {
            super(x, y, w, h, VtpText.text(hueOnly ? "color.hue" : "color.plane")); this.hueOnly = hueOnly;
            setTooltip(Tooltip.create(VtpText.text(hueOnly ? "color.hue_hint" : "color.plane_hint")));
        }
        @Override protected void extractWidget(GuiGraphicsExtractor g, int mx, int my, float delta) {
            int x = getX(), y = getY();
            if (hueOnly) {
                for (int i = 0; i < width; i++)
                    g.fill(x + i, y, x + i + 1, y + height, VtpAccent.hsv(i / (float) (width - 1), 1, 1));
                int cx = x + Math.round(hue * (width - 1));
                g.outline(cx - 2, y, 5, height, 0xFF000000);
                g.outline(cx - 1, y + 1, 3, height - 2, VtpUi.TEXT);
            } else {
                for (int i = 0; i < width; i++)
                    g.fillGradient(x + i, y, x + i + 1, y + height,
                            VtpAccent.hsv(hue, i / (float) (width - 1), 1), 0xFF000000);
                int cx = x + Math.round(saturation * (width - 1));
                int cy = y + Math.round((1 - brightness) * (height - 1));
                g.outline(cx - 3, cy - 3, 7, 7, 0xFF000000);
                g.outline(cx - 2, cy - 2, 5, 5, VtpUi.TEXT);
            }
            if (isFocused()) g.outline(x, y, width, height, VtpUi.TEXT);
        }
        private void pick(double mx, double my) {
            float horizontal = (float) Math.clamp((mx - getX()) / (width - 1), 0, 1);
            if (hueOnly) hue = horizontal;
            else { saturation = horizontal; brightness = 1 - (float) Math.clamp((my - getY()) / (height - 1), 0, 1); }
            changed();
        }
        @Override public void onClick(MouseButtonEvent event, boolean doubleClick) { pick(event.x(), event.y()); }
        @Override protected void onDrag(MouseButtonEvent event, double dx, double dy) { pick(event.x(), event.y()); }
        @Override public boolean keyPressed(KeyEvent event) {
            int key = event.key();
            if (key != InputConstants.KEY_LEFT && key != InputConstants.KEY_RIGHT && key != InputConstants.KEY_UP && key != InputConstants.KEY_DOWN) return false;
            if (hueOnly) hue = Math.clamp(hue + (key == InputConstants.KEY_DOWN || key == InputConstants.KEY_RIGHT ? 1 : -1) / 360f, 0, 1);
            else {
                if (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_RIGHT)
                    saturation = Math.clamp(saturation + (key == InputConstants.KEY_RIGHT ? 0.01f : -0.01f), 0, 1);
                else brightness = Math.clamp(brightness + (key == InputConstants.KEY_UP ? 0.01f : -0.01f), 0, 1);
            }
            changed(); return true;
        }
        @Override protected void updateWidgetNarration(NarrationElementOutput output) {
            output.add(NarratedElementType.TITLE, getMessage());
            output.add(NarratedElementType.USAGE, hueOnly ? tr("color.hue_value", Math.round(hue * 360))
                    : tr("color.plane_value", Math.round(saturation * 100), Math.round(brightness * 100)));
        }
    }
    private final class Swatch extends VtpButtonBase {
        private final int color;
        Swatch(String name, int color, int x, int y, int w) {
            super(x, y, w, SWATCH_HEIGHT, Component.literal(name + " " + VtpAccent.hex(color)),
                    ignored -> setDraft(color));
            this.color = color;
            setTooltip(Tooltip.create(getMessage()));
        }
        @Override protected void extractButton(GuiGraphicsExtractor g, int mx, int my, float delta) {
            boolean marked = draft == color || hoveredOrFocused();
            int inset = marked ? 2 : 1;
            g.fill(getX() + inset, getY() + inset, getX() + width - inset, getY() + height - inset, color);
            if (marked) g.outline(getX(), getY(), width, height, draft == color ? VtpUi.TEXT : VtpUi.MUTED);
        }
    }
}
