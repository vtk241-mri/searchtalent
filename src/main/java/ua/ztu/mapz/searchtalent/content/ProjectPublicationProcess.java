package ua.ztu.mapz.searchtalent.content;

import ua.ztu.mapz.searchtalent.moderation.AutoModerator;
import ua.ztu.mapz.searchtalent.moderation.ModerationStatus;
import ua.ztu.mapz.searchtalent.notifications.NotificationType;
import ua.ztu.mapz.searchtalent.notifications.Notifier;
import ua.ztu.mapz.searchtalent.profiles.User;
import ua.ztu.mapz.searchtalent.shared.RateLimiter;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Процес «Публікація проєкту зі співавторами» — пул «SearchTalent», доріжка «Платформа»
 * BPMN-моделі Лаб. 10 (уточнення діаграми діяльності Лаб. 4).
 * Кожен шлюз BPMN позначено в коментарі; кожна служба — окремий крок.
 */
public class ProjectPublicationProcess {
    /** Таймер «Минуло 14 днів від запрошення». */
    public static final Duration ANSWER_TIMEOUT = Duration.ofDays(14);

    /** Результат подання форми (кінцеві події BPMN і стан очікування). */
    public enum Outcome { PUBLISHED, AWAITING_CO_AUTHORS, HIDDEN, INVALID, RATE_LIMITED }

    /** Відповідь платформи на подання форми; {@code httpStatus} — код відповіді API. */
    public record Submission(Outcome outcome, int httpStatus, Project project, String reason) { }

    /** Дані форми «Заповнити форму, додати співавторів і надіслати». */
    public record ProjectForm(String title, String description, List<User> coAuthors) { }

    private final RateLimiter rateLimiter;
    private final AutoModerator autoModerator;
    private final Notifier notifier;
    private final Clock clock;
    private final AtomicLong ids = new AtomicLong();

    public ProjectPublicationProcess(RateLimiter rateLimiter, AutoModerator autoModerator, Notifier notifier, Clock clock) {
        this.rateLimiter = Objects.requireNonNull(rateLimiter);
        this.autoModerator = Objects.requireNonNull(autoModerator);
        this.notifier = Objects.requireNonNull(notifier);
        this.clock = Objects.requireNonNull(clock);
    }

    /** Від стартової події «Автор відкрив форму нового проєкту» до кінцевої події або очікування відповідей. */
    public Submission submit(User author, ProjectForm form) {
        // «Перевірити ліміт частоти» → шлюз «Ліміт вичерпано (5 спроб за хв)?»
        if (!rateLimiter.tryAcquire(author.getId())) {
            return new Submission(Outcome.RATE_LIMITED, 429, null, "Забагато спроб");
        }
        // «Перевірити дані проєкту» → шлюз «Дані коректні?»; «ні» — «Повернути помилку з причиною»
        String error = validate(form);
        if (error != null) {
            return new Submission(Outcome.INVALID, 400, null, error);
        }
        // «Очистити список співавторів»: без автора й повторів
        List<User> coAuthors = new ArrayList<>(new LinkedHashSet<>(form.coAuthors() == null ? List.of() : form.coAuthors()));
        coAuthors.remove(author);

        Project project = new Project("p" + ids.incrementAndGet(), author, form.title(), form.description(), clock);

        // «Перевірити текст автомодерацією» → шлюз «Текст позначено?»
        var flagged = project.checkAutoModeration(autoModerator);
        if (flagged.isPresent()) {
            // «Зберегти проєкт прихованим»; автор «Ознайомлюється з причиною приховання»
            project.applyDecision(ModerationStatus.REMOVED, "[авто] " + flagged.get());
            notifier.notify(author.getId(), NotificationType.MODERATION_DECISION, project.getId());
            return new Submission(Outcome.HIDDEN, 200, project, flagged.get());
        }

        // «Зберегти чернетку «публікувати після підтверджень»» → шлюз «Є співавтори?»
        project.setPublishAfterConfirmations(!coAuthors.isEmpty());
        if (coAuthors.isEmpty()) {
            publish(project);
            return new Submission(Outcome.PUBLISHED, 201, project, null);
        }
        // «Надіслати запрошення співавторам», «Повідомити автора: очікує підтверджень»
        for (User coAuthor : coAuthors) {
            project.inviteCoAuthor(coAuthor);
            notifier.notify(coAuthor.getId(), NotificationType.CO_AUTHOR_INVITE, project.getId());
        }
        return new Submission(Outcome.AWAITING_CO_AUTHORS, 202, project, "Очікує підтверджень співавторів");
    }

    /**
     * Подієвий шлюз, гілка «Відповідь співавтора»: «Зафіксувати відповідь і час відповіді»,
     * «Повідомити автора про відповідь» → шлюз «Залишилися запрошення pending?».
     */
    public void answer(CoAuthorInvitation invitation, boolean accepted) {
        if (accepted) invitation.accept(); else invitation.decline();
        Material material = invitation.getMaterial();
        notifier.notify(material.getAuthor().getId(),
                accepted ? NotificationType.CO_AUTHOR_ACCEPTED : NotificationType.CO_AUTHOR_DECLINED,
                material.getId());
        if (!material.hasPendingInvitations()) {
            publish(material);
        }
    }

    /**
     * Подієвий шлюз, гілка таймера «Минуло 14 днів від запрошення» (запускає планувальник):
     * «Відкликати запрошення без відповіді», далі публікація з тими, хто прийняв.
     *
     * @return кількість відкликаних запрошень
     */
    public int expireUnanswered(Collection<? extends Material> awaiting) {
        int revoked = 0;
        var now = clock.instant();
        for (Material m : awaiting) {
            if (m.getStatus() != PublicationStatus.DRAFT || !m.hasPendingInvitations()) continue;
            int before = revoked;
            for (CoAuthorInvitation i : List.copyOf(m.getInvitations())) {
                // таймер свій для кожного запрошення: відкликаємо лише ті, де минуло 14 днів
                if (i.getStatus() == InvitationStatus.PENDING && !i.getInvitedAt().plus(ANSWER_TIMEOUT).isAfter(now)) {
                    m.revokeInvitation(i);
                    revoked++;
                }
            }
            if (revoked > before && !m.hasPendingInvitations()) {
                publish(m);
            }
        }
        return revoked;
    }

    /** «Опублікувати проєкт з тими, хто прийняв», «Повідомити співавторів…», «Сповістити підписників автора». */
    private void publish(Material material) {
        material.publish();
        for (User coAuthor : material.getAcceptedCoAuthors()) {
            notifier.notify(coAuthor.getId(), NotificationType.CO_AUTHOR_PUBLISHED, material.getId());
        }
        material.notifyFollowers(notifier);
    }

    private static String validate(ProjectForm form) {
        if (form.title() == null || form.title().isBlank()) return "Вкажіть назву проєкту";
        if (form.coAuthors() != null && form.coAuthors().size() > Material.MAX_CO_AUTHORS) {
            return "Не більше " + Material.MAX_CO_AUTHORS + " співавторів";
        }
        return null;
    }
}
