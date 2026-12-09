package ua.ztu.mapz.searchtalent;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Залежності між пакетами-модулями відповідають діаграмі модулів Лаб. 9 і ADR-001 («лише згори вниз»).
 * Негативний наслідок 1 ADR-001: межі модулів не гарантує мова — тому їх перевіряє цей тест.
 */
class ModuleDependenciesTest {
    private static final String ROOT = "ua.ztu.mapz.searchtalent.";

    /** Дозволені залежності з діаграми модулів (лише модулі, наявні в коді Лаб. 11). */
    private static final Map<String, Set<String>> ALLOWED = Map.of(
            "hiring", Set.of("profiles", "content", "moderation", "notifications", "shared"),
            "content", Set.of("profiles", "moderation", "notifications", "shared"),
            "profiles", Set.of("moderation", "notifications", "shared"),
            "moderation", Set.of("notifications", "shared"),
            "notifications", Set.of("shared"),
            "shared", Set.of(),
            "app", Set.of("hiring", "profiles", "content", "moderation", "notifications", "shared"));

    @Test
    @DisplayName("Модулі залежать лише так, як дозволяє діаграма модулів Лаб. 9")
    void onlyAllowedDependencies() throws IOException {
        Path src = Path.of("src/main/java/ua/ztu/mapz/searchtalent");
        Pattern ref = Pattern.compile(Pattern.quote(ROOT) + "(\\w+)\\.");
        List<String> violations = new ArrayList<>();
        try (Stream<Path> files = Files.walk(src)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String module = src.relativize(file).getName(0).toString();
                assertTrue(ALLOWED.containsKey(module), "Пакет поза діаграмою модулів: " + module);
                Matcher m = ref.matcher(Files.readString(file));
                while (m.find()) {
                    String target = m.group(1);
                    if (!target.equals(module) && !ALLOWED.get(module).contains(target)) {
                        violations.add(file.getFileName() + ": " + module + " → " + target);
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(), "Недозволені залежності: " + violations);
    }
}
