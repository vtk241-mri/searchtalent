package ua.ztu.mapz.searchtalent.content;

import ua.ztu.mapz.searchtalent.profiles.User;

import java.time.Clock;
import java.util.Objects;

/**
 * Клас «Проєкт» (Лаб. 2, рис. 3; на рис. 4 — сусідній). Портфоліо компанії й портфоліо кандидата у відгуку.
 * Множинність «Компанія 0..3 o-- 0..* Проєкт»: проєкт входить до портфоліо не більше ніж трьох компаній.
 */
public class Project extends Material {
    public static final int MAX_COMPANIES = 3;

    private final String description;
    private int companyLinks;

    public Project(String id, User author, String title, String description, Clock clock) {
        super(id, author, title, clock);
        this.description = Objects.requireNonNullElse(description, "");
    }

    /** Викликає компанія, додаючи проєкт до свого портфоліо (Компанія.додатиПроєкт). */
    public void linkCompany() {
        if (companyLinks >= MAX_COMPANIES) {
            throw new IllegalStateException("Проєкт уже входить до портфоліо " + MAX_COMPANIES + " компаній");
        }
        companyLinks++;
    }

    public int getCompanyLinks() { return companyLinks; }
    public String getDescription() { return description; }

    @Override public String getLink() { return "/projects/" + slug; }
    @Override public String objectType() { return "project"; }
    @Override protected String textForModeration() { return description; }
}
