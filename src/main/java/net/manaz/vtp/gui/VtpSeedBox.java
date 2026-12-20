package net.manaz.vtp.gui;

import net.manaz.vtp.VtpText;
import net.manaz.vtp.seed.SeedProvider;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import static net.manaz.vtp.VtpText.tr;

/** Mask both rendering and narration while retaining vanilla text editing and paste support. */
public final class VtpSeedBox extends VtpEditBox {
    public VtpSeedBox(Font font, int x, int y, int width) {
        super(font, x, y, width, 20, VtpText.text("settings.seed_field"));
        addFormatter((text, offset) -> FormattedCharSequence.forward(
                SeedProvider.isSeedVisible() ? text : "*".repeat(text.length()), Style.EMPTY));
    }

    @Override protected MutableComponent createNarrationMessage() {
        return SeedProvider.isSeedVisible() ? super.createNarrationMessage()
                : Component.literal(tr(getValue().isEmpty() ? "settings.seed_empty" : "settings.seed_hidden"));
    }
}
