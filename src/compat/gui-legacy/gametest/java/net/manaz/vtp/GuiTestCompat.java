package net.manaz.vtp;

import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.input.KeyEvent;

/** 26.1–26.3 test input and widget-state helpers. */
final class GuiTestCompat {
    private GuiTestCompat() {}
    static boolean visible(AbstractWidget widget) { return widget.visible; }
    static KeyEvent key(int key) { return new KeyEvent(key, 0, 0); }
}
