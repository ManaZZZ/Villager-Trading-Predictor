package net.manaz.vtp.gui;

import com.mojang.blaze3d.platform.InputConstants;
import net.manaz.vtp.command.VtpKeybinds;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.*;
import net.minecraft.network.chat.Component;

/** Every page of the menu: the key that opens it and the inventory key both close it, unless a text field has the cursor. */
abstract class VtpMenuScreen extends VtpScreenBase {
    /** The key press that opened the menu must not close it again by repeating. */
    private boolean held = VtpKeybinds.getOpenGuiKey().isDown();

    protected VtpMenuScreen(Component title) { super(title); }
    /** Leaves the whole menu, where {@link #onClose} may only go back one page. */
    protected void closeMenu() { onClose(); }

    private static KeyMapping inventoryKey() { return Minecraft.getInstance().options.keyInventory; }
    @Override public boolean keyPressed(KeyEvent event) {
        if (super.keyPressed(event)) return true;
        if (getFocused() instanceof EditBox box && box.canConsumeInput()) return false;
        boolean open = VtpKeybinds.getOpenGuiKey().matches(event);
        if (!open && !inventoryKey().matches(event)) return false;
        if (!open || !held) closeMenu();
        return true;
    }
    @Override public boolean keyReleased(KeyEvent event) {
        if (VtpKeybinds.getOpenGuiKey().matches(event)) held = false;
        return super.keyReleased(event);
    }
    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            // A click beside a text field leaves it, so that the keys above work again.
            if (getFocused() instanceof EditBox) setFocused(null);
            return false;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT
                || !VtpKeybinds.getOpenGuiKey().matchesMouse(event) && !inventoryKey().matchesMouse(event)) return false;
        closeMenu();
        return true;
    }
}
