package net.manaz.vtp;

import net.minecraft.client.resources.language.I18n;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

/** All wording lives in assets/villager-trading-predictor/lang, so that a resource pack or a language file can translate it. */
public final class VtpText {
    private static final String PREFIX = "villager-trading-predictor.";
    private VtpText() {}
    public static String tr(String key, Object... args) { return I18n.get(PREFIX + key, args); }
    public static Component text(String key, Object... args) { return Component.literal(tr(key, args)); }
    /** Chat messages say which mod they are from. */
    public static Component chat(String key, Object... args) { return chatLine(tr(key, args)); }
    public static Component chatLine(String message) { return Component.literal("[VTP] " + message); }

    /** Vanilla's own name for a profession tier. */
    public static String level(int tier) { return I18n.get("merchant.level." + tier); }
    /** The translation for a key that may not exist, or else the given text. */
    public static String orElse(String key, String otherwise) { return Language.getInstance().getOrDefault(key, otherwise); }
    /** The same for one of this mod's own keys. */
    public static String ownOrElse(String key, String otherwise) { return orElse(PREFIX + key, otherwise); }
}
