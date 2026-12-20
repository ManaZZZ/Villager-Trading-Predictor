package net.manaz.vtp.gui;

import net.manaz.vtp.VtpText;
import net.manaz.vtp.compat.ClientCompat;

import net.manaz.vtp.trade.TradeDataLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import java.util.*;
import java.util.function.Consumer;

import static net.manaz.vtp.VtpText.tr;

/** One HUD-width panel whose header is the search field. */
final class EnchantmentPickerScreen extends VtpMenuScreen {
    private final Screen parent;
    private final Consumer<Holder<Enchantment>> onChoose;
    private String query = "";
    private VtpList list;
    private int x, y, w, h;
    EnchantmentPickerScreen(Screen parent, Consumer<Holder<Enchantment>> onChoose) {
        super(VtpText.text("calibrate.choose")); this.parent = parent; this.onChoose = onChoose;
    }
    @Override protected void init() {
        w = Math.min(VtpUi.PANEL, width - 12);
        int total = Math.min(VtpSettingsScreen.MAX_HEIGHT, height - 12);
        h = total - VtpUi.CONTROL - VtpUi.GAP;
        x = (width - w) / 2; y = (height - total) / 2;
        EditBox search = addRenderableWidget(new VtpEditBox(font, x + 25, y + 4, w - 33, 18, VtpText.text("targets.search_enchantments")));
        search.setValue(query); search.setHint(VtpText.text("targets.search_enchantments"));
        list = addRenderableWidget(VtpList.inPanel(x, y + VtpUi.HEADER, w, h - VtpUi.HEADER - 4, VtpUi.ROW, tr("targets.enchantments")));
        list.empty(tr("targets.no_enchantment"));
        search.setResponder(value -> { query = value; list.offset(0); refresh(); });
        refresh(); setInitialFocus(search);
        addRenderableWidget(new VtpButton(tr("back"), (width - 100) / 2, y + h + VtpUi.GAP, 100, this::onClose));
    }
    private void refresh() {
        String filter = query.trim().toLowerCase(Locale.ROOT);
        list.entries(TradeDataLoader.getTradeableEnchantments().stream()
                .sorted(Comparator.comparing(e -> e.value().description().getString()))
                .filter(e -> e.value().description().getString().toLowerCase(Locale.ROOT).contains(filter))
                .map(e -> VtpList.Entry.text(e.value().description().getString())
                        .action(() -> { onChoose.accept(e); onClose(); })).toList());
    }
    @Override protected void extractScreen(GuiGraphicsExtractor g, int mx, int my, float delta) {
        VtpUi.frame(g, x, y, w, h);
        g.item(VtpIcons.of(Items.SPYGLASS), x + 7, y + 5);
        extractWidgets(g, mx, my, delta);
    }
    @Override public void onClose() { ClientCompat.setScreen(minecraft, parent); }
    @Override protected void closeMenu() { onClose(); if (parent instanceof VtpMenuScreen menu) menu.closeMenu(); }
    @Override public boolean isPauseScreen() { return false; }
}
