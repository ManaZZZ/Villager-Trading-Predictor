package net.manaz.vtp.command;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NameArgumentTest {
    @Test void aWordMayContainANamespace() throws CommandSyntaxException {
        var reader = new StringReader("some_mod:fancy 3");
        assertEquals("some_mod:fancy", NameArgument.word("clear").parse(reader));
        assertEquals(" 3", reader.getRemaining());
    }
    @Test void theRestKeepsItsSpaces() throws CommandSyntaxException {
        var reader = new StringReader("fire_aspect 2; knockback 2");
        assertEquals("fire_aspect 2; knockback 2", NameArgument.rest("reset").parse(reader));
        assertFalse(reader.canRead());
    }
    @Test void subcommandsAreNotNames() {
        for (String input : new String[]{"clear", "clear 2", ""})
            assertEquals(0, assertThrows(CommandSyntaxException.class, () -> NameArgument.word("clear").parse(new StringReader(input))).getCursor(), input);
        assertThrows(CommandSyntaxException.class, () -> NameArgument.rest("reset", "confirm").parse(new StringReader("confirm 3")));
        assertDoesNotThrow(() -> NameArgument.word("clear").parse(new StringReader("clearing 1")));
    }
}
