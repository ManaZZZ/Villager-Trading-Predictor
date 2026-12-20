package net.manaz.vtp;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import static org.junit.jupiter.api.Assertions.*;

/** The compiler does not notice a misspelled key; the player would see it on screen. */
class TranslationTest {
    private static final String PREFIX = "villager-trading-predictor.";
    /** Keys that the code puts together, such as "tab." and the name of the tab. */
    private static final List<String> COMPOSED = List.of("biome.", "color.", "help.", "hide.", "tab.");

    private static Map<String, String> texts() throws IOException {
        Map<String, String> texts = new TreeMap<>();
        try (var reader = new InputStreamReader(Objects.requireNonNull(TranslationTest.class.getResourceAsStream(
                "/assets/villager-trading-predictor/lang/en_us.json")), StandardCharsets.UTF_8)) {
            JsonParser.parseReader(reader).getAsJsonObject().entrySet().stream().filter(e -> e.getKey().startsWith(PREFIX))
                    .forEach(e -> texts.put(e.getKey().substring(PREFIX.length()), e.getValue().getAsString()));
        }
        return texts;
    }
    private static String sources() throws IOException {
        // Tests run inside the folder of one Minecraft version.
        Path root = Path.of("..", "src", "main", "java");
        assertTrue(Files.isDirectory(root), root.toAbsolutePath().toString());
        StringBuilder sources = new StringBuilder();
        try (var files = Files.walk(root)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).sorted().toList()) sources.append(Files.readString(file));
        }
        return sources.toString();
    }

    @Test void everyKeyInTheCodeHasAText() throws IOException {
        var texts = texts();
        var calls = Pattern.compile("(?<![\\w.])(?:tr|VtpText[.](?:text|chat)|say|fail|villager)[(](?:\\w+[(][^)]*[)], |source, )?\"([a-z_.]+)\"").matcher(sources());
        int found = 0;
        while (calls.find()) {
            String key = calls.group(1);
            found++;
            if (!key.endsWith(".")) assertTrue(texts.containsKey(key), key);
        }
        assertTrue(found > 200, "Only " + found + " calls were recognized");
    }
    @Test void everyTextIsUsed() throws IOException {
        String sources = sources();
        for (String key : texts().keySet())
            assertTrue(COMPOSED.stream().anyMatch(key::startsWith) || sources.contains("\"" + key + "\""), key);
    }
    @Test void everyTextCanBeFormatted() throws IOException {
        Object[] arguments = {"a", "b", "c", "d", "e"};
        texts().forEach((key, text) -> {
            assertFalse(text.isBlank(), key);
            assertDoesNotThrow(() -> String.format(text, arguments), key);
            // Other placeholders work in Java but not in Minecraft.
            assertEquals("", text.replaceAll("%(?:%|s|[0-9][$]s)", "").replaceAll("[^%]", ""), key);
        });
    }
}
