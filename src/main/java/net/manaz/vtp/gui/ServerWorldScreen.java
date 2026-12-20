package net.manaz.vtp.gui;

import net.manaz.vtp.VtpPersistence;
import net.manaz.vtp.VtpText;
import net.manaz.vtp.compat.ClientCompat;
import net.manaz.vtp.seed.ServerWorlds;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.Items;
import java.util.*;

import static net.manaz.vtp.VtpText.tr;

/** One HUD-width panel with this server's worlds; the field in its header adds another. */
final class ServerWorldScreen extends VtpMenuScreen {
    private static final int ROWS = 8, HINT = 34;
    private final Screen parent;
    private String name = "";
    private VtpList list;
    private int x, y, w, h;
    ServerWorldScreen(Screen parent) { super(VtpText.text("worlds.title")); this.parent = parent; }

    /** The unnamed world is called the main one. */
    static String label(String world) { return world.isEmpty() ? tr("worlds.main") : world; }

    @Override protected void init() {
        w = Math.min(VtpUi.PANEL, width - 12);
        int total = Math.min(VtpUi.HEADER + ROWS * VtpUi.ROW + 4 + HINT + VtpUi.GAP + VtpUi.CONTROL, height - 12);
        h = total - VtpUi.CONTROL - VtpUi.GAP;
        x = (width - w) / 2; y = (height - total) / 2;
        EditBox box = addRenderableWidget(new VtpEditBox(font, x + 25, y + 4, w - 33 - 38, 18, VtpText.text("worlds.name")));
        box.setMaxLength(ServerWorlds.MAX_NAME); box.setValue(name); box.setHint(VtpText.text("worlds.name"));
        Button add = addRenderableWidget(new VtpButton(tr("worlds.add"), x + w - 42, y + 4, 34, () -> choose(name)).flat(18));
        add.active = !name.isBlank();
        box.setResponder(value -> { name = value; add.active = !value.isBlank(); });
        list = addRenderableWidget(VtpList.inPanel(x, y + VtpUi.HEADER, w, h - VtpUi.HEADER - 4 - HINT, VtpUi.ROW, tr("worlds.title")));
        refresh();
        addRenderableWidget(new VtpButton(tr("back"), (width - 100) / 2, y + h + VtpUi.GAP, 100, this::onClose));
    }
    private void refresh() {
        List<VtpList.Entry> entries = new ArrayList<>();
        entries.add(entry(""));
        for (String world : ServerWorlds.names())
            entries.add(world.equals(ServerWorlds.selected()) ? entry(world)
                    : entry(world).remove(() -> { ServerWorlds.remove(world); refresh(); }));
        list.entries(entries);
    }
    private VtpList.Entry entry(String world) {
        return VtpList.Entry.text(label(world)).action(() -> choose(world))
                .mark(world.equals(ServerWorlds.selected()) ? VtpList.Mark.SELECTED : VtpList.Mark.NONE);
    }
    private void choose(String world) {
        VtpPersistence.changeWorld(world);
        // The page this was opened from still shows the other world's seed.
        ClientCompat.setScreen(minecraft, new VtpSettingsScreen());
    }
    @Override protected void extractScreen(GuiGraphicsExtractor g, int mx, int my, float delta) {
        VtpUi.frame(g, x, y, w, h);
        g.item(VtpIcons.of(Items.FILLED_MAP), x + 7, y + 5);
        VtpUi.note(g, font, tr("worlds.hint"), x + VtpUi.PAD, y + h - HINT, w - 2 * VtpUi.PAD, 3, VtpUi.MUTED, mx, my);
        extractWidgets(g, mx, my, delta);
    }
    @Override public void onClose() { ClientCompat.setScreen(minecraft, parent); }
    @Override protected void closeMenu() { onClose(); if (parent instanceof VtpMenuScreen menu) menu.closeMenu(); }
    @Override public boolean isPauseScreen() { return false; }
}
