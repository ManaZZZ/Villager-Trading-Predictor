package net.manaz.vtp.command;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.manaz.vtp.VtpText;
import java.util.Set;

/**
 * Text up to the next space, or up to the end. Unlike Brigadier's own words it may contain a colon, so it also takes
 * names such as {@code mod:enchantment}. Words that are subcommands in the same place are refused; otherwise
 * Brigadier warns about every one of them when the player joins a world.
 */
record NameArgument(boolean greedy, Set<String> reserved) implements ArgumentType<String> {
    private static final SimpleCommandExceptionType INVALID = new SimpleCommandExceptionType(() -> VtpText.tr("command.name"));
    static NameArgument word(String... reserved) { return new NameArgument(false, Set.of(reserved)); }
    static NameArgument rest(String... reserved) { return new NameArgument(true, Set.of(reserved)); }

    @Override public String parse(StringReader reader) throws CommandSyntaxException {
        String rest = reader.getRemaining(), first = rest.split(" ", 2)[0];
        if (first.isEmpty() || reserved.contains(first)) throw INVALID.createWithContext(reader);
        String value = greedy ? rest : first;
        reader.setCursor(reader.getCursor() + value.length());
        return value;
    }
}
