package ua.ztu.mapz.searchtalent.moderation;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Автомодерація (BPMN Лаб. 10: бізнес-правило «Перевірити текст автомодерацією», шлюз «Текст позначено?»).
 * Повертає причину позначення або порожнє значення, якщо текст чистий.
 */
@FunctionalInterface
public interface AutoModerator {
    Optional<String> screen(String text);

    /** Перевірка за списком заборонених слів: категорія → слова. */
    static AutoModerator blocklist(Map<String, List<String>> termsByCategory) {
        return text -> {
            String lower = text == null ? "" : text.toLowerCase(Locale.ROOT);
            return termsByCategory.entrySet().stream()
                    .filter(e -> e.getValue().stream().anyMatch(t -> lower.contains(t.toLowerCase(Locale.ROOT))))
                    .map(e -> "Виявлено: " + e.getKey())
                    .findFirst();
        };
    }
}
