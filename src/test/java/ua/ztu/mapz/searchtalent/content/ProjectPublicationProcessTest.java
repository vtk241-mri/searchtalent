package ua.ztu.mapz.searchtalent.content;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ua.ztu.mapz.searchtalent.MutableClock;
import ua.ztu.mapz.searchtalent.content.ProjectPublicationProcess.Outcome;
import ua.ztu.mapz.searchtalent.content.ProjectPublicationProcess.ProjectForm;
import ua.ztu.mapz.searchtalent.moderation.AutoModerator;
import ua.ztu.mapz.searchtalent.moderation.ModerationStatus;
import ua.ztu.mapz.searchtalent.notifications.NotificationType;
import ua.ztu.mapz.searchtalent.notifications.Notifier;
import ua.ztu.mapz.searchtalent.profiles.User;
import ua.ztu.mapz.searchtalent.shared.RateLimiter;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ua.ztu.mapz.searchtalent.notifications.NotificationType.*;

/**
 * Сценарні тести С-01–С-06 з {@code models/Лаб10_тест_кейси.csv}: процес «Публікація проєкту зі співавторами»
 * (BPMN-модель Лаб. 10, діаграма діяльності Лаб. 4). Разом проходять кожен вихід кожного шлюзу.
 */
class ProjectPublicationProcessTest {

    record Sent(String to, NotificationType type) { }

    static class RecordingNotifier implements Notifier {
        final List<Sent> sent = new ArrayList<>();
        @Override public void notify(String recipientId, NotificationType type, String objectId) {
            sent.add(new Sent(recipientId, type));
        }
        long count(String to, NotificationType type) {
            return sent.stream().filter(s -> s.to().equals(to) && s.type() == type).count();
        }
        long count(NotificationType type) {
            return sent.stream().filter(s -> s.type() == type).count();
        }
    }

    private MutableClock clock;
    private RecordingNotifier notifier;
    private ProjectPublicationProcess process;
    private User author;
    private User co1;
    private User co2;
    private User follower;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(MutableClock.at(2026, 11, 20, 12, 0, 0));
        notifier = new RecordingNotifier();
        process = new ProjectPublicationProcess(
                new RateLimiter(5, Duration.ofSeconds(60), clock),
                AutoModerator.blocklist(Map.of("sexual", List.of("заборонене-слово"))),
                notifier, clock);
        author = new User("author", "Автор");
        co1 = new User("co1", "Співавтор 1");
        co2 = new User("co2", "Співавтор 2");
        follower = new User("f1", "Підписник");
        follower.follow(author);
    }

    private ProjectForm form(String title, List<User> coAuthors) {
        return new ProjectForm(title, "Сервіс бронювання переговорних кімнат", coAuthors);
    }

    @Test
    @DisplayName("С-01 Публікація без співавторів")
    void c01_noCoAuthors() {
        var s = process.submit(author, form("Бронювання", List.of()));
        assertEquals(Outcome.PUBLISHED, s.outcome());
        assertEquals(PublicationStatus.PUBLISHED, s.project().getStatus());
        assertEquals(1, notifier.count("f1", NEW_CONTENT), "підписників сповіщено");
        assertEquals(0, notifier.count(CO_AUTHOR_INVITE), "запрошень не надіслано");
    }

    @Test
    @DisplayName("С-02 Помилка у формі, двоє співавторів прийняли")
    void c02_errorThenTwoAccepted() {
        var first = process.submit(author, form("", List.of(co1, co2)));
        assertEquals(Outcome.INVALID, first.outcome());
        assertNull(first.project(), "проєкт не збережено, форма лишається чернеткою");

        var second = process.submit(author, form("Бронювання", List.of(co1, co2)));
        assertEquals(Outcome.AWAITING_CO_AUTHORS, second.outcome());
        Project p = second.project();
        assertEquals(PublicationStatus.DRAFT, p.getStatus());
        assertTrue(p.isPublishAfterConfirmations());

        process.answer(p.getInvitations().get(0), true);
        assertEquals(PublicationStatus.DRAFT, p.getStatus(), "лишилося pending-запрошення");
        process.answer(p.getInvitations().get(1), true);

        assertEquals(PublicationStatus.PUBLISHED, p.getStatus());
        assertEquals(List.of(co1, co2), p.getAcceptedCoAuthors());
        assertEquals(2, notifier.count("author", CO_AUTHOR_ACCEPTED), "автор отримав 2 сповіщення про відповіді");
        assertEquals(2, notifier.count(CO_AUTHOR_PUBLISHED));
        assertEquals(1, notifier.count("f1", NEW_CONTENT));
    }

    @Test
    @DisplayName("С-03 Автомодерація позначила текст")
    void c03_autoModerationFlagged() {
        var s = process.submit(author, new ProjectForm("Проєкт", "текст містить заборонене-слово", List.of(co1)));
        assertEquals(Outcome.HIDDEN, s.outcome());
        assertEquals(ModerationStatus.REMOVED, s.project().getModerationStatus());
        assertNotNull(s.reason(), "автор бачить причину");
        assertEquals(1, notifier.count("author", MODERATION_DECISION));
        assertEquals(0, notifier.count(CO_AUTHOR_INVITE), "запрошення співавтору не надіслано");
        assertEquals(0, notifier.count(NEW_CONTENT), "підписників не сповіщено");
    }

    @Test
    @DisplayName("С-04 Шоста спроба за хвилину — 429")
    void c04_rateLimited() {
        for (int i = 1; i <= 5; i++) {
            clock.advance(Duration.ofSeconds(5));
            assertEquals(Outcome.PUBLISHED, process.submit(author, form("Проєкт " + i, List.of())).outcome());
        }
        var sixth = process.submit(author, form("Проєкт 6", List.of()));
        assertEquals(Outcome.RATE_LIMITED, sixth.outcome());
        assertEquals(429, sixth.httpStatus());
        assertNull(sixth.project(), "проєкт не створено");
        clock.advance(Duration.ofSeconds(10));
        assertEquals(Outcome.RATE_LIMITED, process.submit(author, form("Проєкт 7", List.of())).outcome(),
                "лічильник не скинуто до кінця вікна");
    }

    @Test
    @DisplayName("С-05 Співавтор мовчить 14 днів")
    void c05_timer14Days() {
        Project p = process.submit(author, form("Бронювання", List.of(co1, co2))).project();
        process.answer(p.getInvitations().get(0), true);

        clock.advance(Duration.ofDays(14).minusSeconds(1));
        assertEquals(0, process.expireUnanswered(List.of(p)), "таймер ще не спрацював");
        clock.advance(Duration.ofSeconds(1));
        assertEquals(1, process.expireUnanswered(List.of(p)));

        assertEquals(PublicationStatus.PUBLISHED, p.getStatus());
        assertEquals(List.of(co1), p.getAcceptedCoAuthors());
        assertEquals(1, p.getInvitations().size(), "запрошення другого відкликано");
        assertEquals(1, notifier.count("author", CO_AUTHOR_ACCEPTED));
        assertEquals(1, notifier.count("f1", NEW_CONTENT));
    }

    @Test
    @DisplayName("С-05а Відповідь після таймера: відкликане запрошення не приймається, проєкт не змінюється")
    void c05a_lateAnswerAfterRevocation() {
        Project p = process.submit(author, form("Бронювання", List.of(co1, co2))).project();
        CoAuthorInvitation silent = p.getInvitations().get(1);
        process.answer(p.getInvitations().get(0), true);
        clock.advance(ProjectPublicationProcess.ANSWER_TIMEOUT);
        process.expireUnanswered(List.of(p));

        assertThrows(IllegalStateException.class, () -> process.answer(silent, true));
        assertEquals(InvitationStatus.PENDING, silent.getStatus(), "відповідь не зафіксовано");
        assertEquals(1, notifier.count("author", CO_AUTHOR_ACCEPTED), "автора не сповіщено про відповідь");
        assertEquals(List.of(co1), p.getAcceptedCoAuthors());
        assertEquals(0, notifier.count("co2", CO_AUTHOR_PUBLISHED));
        assertEquals(1, notifier.count("f1", NEW_CONTENT), "підписників сповіщено один раз");
    }

    @Test
    @DisplayName("С-06 Усі співавтори відхилили")
    void c06_allDeclined() {
        Project p = process.submit(author, form("Бронювання", List.of(co1, co2))).project();
        process.answer(p.getInvitations().get(0), false);
        process.answer(p.getInvitations().get(1), false);
        assertEquals(PublicationStatus.PUBLISHED, p.getStatus());
        assertTrue(p.getAcceptedCoAuthors().isEmpty(), "опубліковано лише від імені автора");
        assertEquals(0, notifier.count(CO_AUTHOR_PUBLISHED));
        assertEquals(1, notifier.count("f1", NEW_CONTENT));
    }
}
