package ua.ztu.mapz.searchtalent.hiring;

import ua.ztu.mapz.searchtalent.content.Project;
import ua.ztu.mapz.searchtalent.notifications.NotificationType;
import ua.ztu.mapz.searchtalent.profiles.User;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Клас «ВідгукНаВакансію» (Лаб. 2, рис. 4). Створює лише {@link Vacancy#apply}.
 * Інваріант «Відгуки» (Z, Лаб. 7): відкликаний ⇒ вкладень немає; інакше 1 ≤ #вкладення ≤ максПроєктів.
 */
public class VacancyApplication {
    private final Vacancy vacancy;
    private final User candidate;            // Користувач "1" -- "0..*" ВідгукНаВакансію : подає
    private final String coverLetter;
    private final Instant submittedAt;
    private final List<Project> projects;    // портфоліо кандидата
    private ApplicationStatus status = ApplicationStatus.NEW;
    private Instant viewedAt;
    private Instant withdrawnAt;

    VacancyApplication(Vacancy vacancy, User candidate, String coverLetter, List<Project> projects, Instant submittedAt) {
        this.vacancy = Objects.requireNonNull(vacancy);
        this.candidate = Objects.requireNonNull(candidate);
        this.coverLetter = Objects.requireNonNullElse(coverLetter, "");
        this.projects = new ArrayList<>(projects);
        this.submittedAt = submittedAt;
    }

    /** змінитиСтатус(новий): рішення компанії; відкликаний відгук не змінюється, відкликати — лише {@link #withdraw()}. */
    public void changeStatus(ApplicationStatus newStatus) {
        Objects.requireNonNull(newStatus);
        if (status == ApplicationStatus.WITHDRAWN) throw new IllegalStateException("Відгук відкликано");
        if (newStatus == ApplicationStatus.WITHDRAWN || newStatus == ApplicationStatus.NEW) {
            throw new IllegalArgumentException("Недопустимий новий статус: " + newStatus);
        }
        if (viewedAt == null) viewedAt = vacancy.now();     // переглянутоО — перше рішення компанії
        status = newStatus;
        vacancy.getCompany().notifier().notify(candidate.getId(), NotificationType.APPLICATION_STATUS, vacancy.getId());
    }

    /** відкликати() (Z «ВідкликатиВідгук»): передумова — ще не відкликаний; вкладення' = ∅. */
    public void withdraw() {
        if (status == ApplicationStatus.WITHDRAWN) throw new IllegalStateException("Відгук уже відкликано");
        status = ApplicationStatus.WITHDRAWN;
        withdrawnAt = vacancy.now();
        projects.clear();
    }

    public Vacancy getVacancy() { return vacancy; }
    public User getCandidate() { return candidate; }
    public String getCoverLetter() { return coverLetter; }
    public Instant getSubmittedAt() { return submittedAt; }
    public ApplicationStatus getStatus() { return status; }
    public Instant getViewedAt() { return viewedAt; }
    public Instant getWithdrawnAt() { return withdrawnAt; }
    public List<Project> getProjects() { return Collections.unmodifiableList(projects); }
}
