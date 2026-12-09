package ua.ztu.mapz.searchtalent.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Журнал у пам'яті — для локального запуску без бази даних. */
public class InMemoryVacancyEventLog implements VacancyEventLog {
    private final Map<String, List<String>> log = new ConcurrentHashMap<>();

    @Override
    public void append(String vacancyId, String event, String newState) {
        log.computeIfAbsent(vacancyId, k -> new ArrayList<>()).add(event + " -> " + newState);
    }

    @Override
    public List<String> history(String vacancyId) {
        return List.copyOf(log.getOrDefault(vacancyId, List.of()));
    }
}
