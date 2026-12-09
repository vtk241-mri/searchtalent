package ua.ztu.mapz.searchtalent.profiles;

import java.util.Locale;
import java.util.Objects;

/** Клас «Навичка» (Лаб. 2, рис. 2; на рис. 4 — сусідній). Навички порівнюються за назвою без регістру. */
public final class Skill {
    private final String name;

    public Skill(String name) {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Назва навички обов'язкова");
        this.name = name.trim();
    }

    public String getName() { return name; }

    @Override
    public boolean equals(Object o) {
        return o instanceof Skill s && s.name.equalsIgnoreCase(name);
    }

    @Override
    public int hashCode() { return Objects.hash(name.toLowerCase(Locale.ROOT)); }

    @Override
    public String toString() { return name; }
}
