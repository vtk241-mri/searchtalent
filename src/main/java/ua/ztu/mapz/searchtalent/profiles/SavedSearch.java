package ua.ztu.mapz.searchtalent.profiles;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Клас «ЗбереженийПошук» (Лаб. 2, рис. 2; на рис. 4 — сусідній, асоціація «надсилає» з Вакансією 0..* — 0..*).
 * Добір вакансій за фільтрами виконує модуль «Найм» ({@code Vacancy.matches}), бо «Профілі» не можуть
 * залежати від «Найму» (діаграма модулів Лаб. 9).
 */
public class SavedSearch {
    private final User owner;
    private final String name;
    private final String mode;
    private final Map<String, String> filters;
    private final boolean notifyByEmail;

    public SavedSearch(User owner, String name, String mode, Map<String, String> filters, boolean notifyByEmail) {
        this.owner = Objects.requireNonNull(owner, "власник");
        this.name = Objects.requireNonNull(name, "назва");
        this.mode = Objects.requireNonNull(mode, "режим");
        this.filters = Collections.unmodifiableMap(new LinkedHashMap<>(filters));
        this.notifyByEmail = notifyByEmail;
    }

    /** сформуватиПосилання(): посилання на сторінку пошуку з тими самими фільтрами. */
    public String buildLink() {
        String query = filters.entrySet().stream()
                .map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
                .collect(Collectors.joining("&"));
        return "/" + mode + (query.isEmpty() ? "" : "?" + query);
    }

    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }

    public User getOwner() { return owner; }
    public String getName() { return name; }
    public String getMode() { return mode; }
    public Map<String, String> getFilters() { return filters; }
    public boolean isNotifyByEmail() { return notifyByEmail; }
}
