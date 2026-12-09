package ua.ztu.mapz.searchtalent.profiles;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Клас «Користувач» — на діаграмі пакета «Компанії та найм» (Лаб. 2, рис. 4) сусідній клас без членів.
 * Реалізовано лише те, чого потребують асоціації найму й процес публікації: ідентифікатор, ім'я
 * і підписники (Користувач.підписатися(автор), рис. 2).
 */
public class User {
    private final String id;
    private final String name;
    private final Set<User> followers = new LinkedHashSet<>();

    public User(String id, String name) {
        this.id = Objects.requireNonNull(id, "id");
        this.name = Objects.requireNonNull(name, "ім'я");
    }

    /** підписатися(автор): поточний користувач стає підписником автора. */
    public void follow(User author) {
        if (author == this) throw new IllegalArgumentException("Не можна підписатися на себе");
        author.followers.add(this);
    }

    public Set<User> getFollowers() { return Collections.unmodifiableSet(followers); }
    public String getId() { return id; }
    public String getName() { return name; }

    @Override
    public String toString() { return name; }
}
