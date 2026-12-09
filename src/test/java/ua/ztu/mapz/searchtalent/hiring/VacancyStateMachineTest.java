package ua.ztu.mapz.searchtalent.hiring;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import ua.ztu.mapz.searchtalent.MutableClock;
import ua.ztu.mapz.searchtalent.notifications.NotificationType;
import ua.ztu.mapz.searchtalent.notifications.Notifier;
import ua.ztu.mapz.searchtalent.profiles.User;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ua.ztu.mapz.searchtalent.hiring.VacancyEvent.*;
import static ua.ztu.mapz.searchtalent.hiring.VacancyState.*;

/**
 * Тест-кейси ТК-01–ТК-26 з {@code models/Лаб10_тест_кейси.csv} (діаграма станів «Вакансія»)
 * і перевірка всіх прихованих шляхів таблиці «стан × подія» (Лаб. 10, розд. 4.2).
 */
class VacancyStateMachineTest {

    /** Записує дії entry/exit стану «Кошик». */
    static class RecordingTrash implements TrashCopyStore {
        int saved;
        int deleted;
        @Override public void saveCopy(Vacancy v) { saved++; }
        @Override public void deleteCopy(Vacancy v) { deleted++; }
    }

    /** Записує надіслані сповіщення. */
    static class RecordingNotifier implements Notifier {
        final List<String> sent = new ArrayList<>();
        @Override public void notify(String recipientId, NotificationType type, String objectId) {
            sent.add(recipientId + ":" + type);
        }
    }

    private static final Instant T0 = MutableClock.at(2026, 10, 2, 9, 0, 0);
    private static final String TEXT_120 = "x".repeat(120);

    private MutableClock clock;
    private RecordingTrash trash;
    private RecordingNotifier notifier;
    private User recruiter;
    private Company company;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(T0);
        trash = new RecordingTrash();
        notifier = new RecordingNotifier();
        recruiter = new User("u1", "Рекрутер");
        company = new Company("acme", "Acme", "product", recruiter, clock);
        company.verifyByDomain(company.requestDomainVerification());   // верифікована компанія
        company.setTrashCopyStore(trash);
        company.setNotifier(notifier);
    }

    /** Чернетка виду «фриланс» з текстом опису 120 символів (передумова ТК-03–ТК-10). */
    private Vacancy freelanceDraft() {
        Vacancy v = company.createVacancy(recruiter, "Верстальник", VacancyKind.FREELANCE);
        v.setDescription(TEXT_120);
        return v;
    }

    /** Чернетка виду «робота» з текстом опису заданої довжини (ТК-11–ТК-14). */
    private Vacancy jobDraft(int descriptionLength, boolean withPay) {
        Vacancy v = company.createVacancy(recruiter, "Java-розробник", VacancyKind.JOB);
        v.setDescription("а".repeat(descriptionLength));
        if (withPay) v.setPay(1000, 2000);
        return v;
    }

    /** Переводить вакансію в заданий стан найкоротшим шляхом діаграми станів. */
    private Vacancy driveTo(VacancyState target) {
        Vacancy v = freelanceDraft();
        switch (target) {
            case DRAFT -> { }
            case TRASH -> v.delete();
            case OPEN -> v.publish(recruiter);
            case CLOSED -> { v.publish(recruiter); v.close(recruiter); }
            case EXPIRED -> {
                v.publish(recruiter);
                clock.advance(Vacancy.VALIDITY);
                v.closeIfExpired();
            }
            default -> throw new IllegalArgumentException(target.name());
        }
        assertEquals(target, v.getState());
        return v;
    }

    // ---------- базові шляхи ----------

    @Test
    @DisplayName("ТК-01 Видалення й стирання чернетки (T1, T7, T9)")
    void tk01_deleteAndEraseDraft() {
        Vacancy v = company.createVacancy(recruiter, "Верстальник", VacancyKind.FREELANCE);
        assertEquals(DRAFT, v.getState());
        v.delete();
        assertEquals(TRASH, v.getState());
        v.erase(true);
        assertEquals(ERASED, v.getState());
        assertEquals(1, trash.saved);
        assertEquals(1, trash.deleted);
        assertFalse(company.getVacancies().contains(v), "вакансію стерто");
    }

    @Test
    @DisplayName("ТК-02 Відновлення чернетки з кошика (T1, T7, T8, T9)")
    void tk02_restoreDraft() {
        Vacancy v = freelanceDraft();
        v.delete();
        v.restore();
        assertEquals(DRAFT, v.getState());
        assertNull(v.getValidUntil(), "після відновлення дійснаДо = ∅");
        v.delete();
        v.erase(true);
        assertEquals(ERASED, v.getState());
        assertEquals(2, trash.saved);
        assertEquals(2, trash.deleted);
    }

    @Test
    @DisplayName("ТК-03 Видалення відкритої вакансії (T1, T2, T7, T9)")
    void tk03_deleteOpen() {
        Vacancy v = freelanceDraft();
        v.publish(recruiter);
        assertEquals(OPEN, v.getState());
        assertEquals(T0.plus(Duration.ofDays(60)), v.getValidUntil());
        v.delete();
        assertEquals(TRASH, v.getState());
        v.erase(true);
        assertEquals(ERASED, v.getState());
    }

    @Test
    @DisplayName("ТК-04 Відновлення відкритої вакансії (T2, T7, T8, T9)")
    void tk04_restoreOpen() {
        Vacancy v = freelanceDraft();
        v.publish(recruiter);
        v.delete();
        clock.advance(Duration.ofDays(3));
        v.restore();
        assertEquals(OPEN, v.getState());
        assertEquals(T0.plus(Duration.ofDays(60)), v.getValidUntil(), "відновлення не змінює дійснаДо");
        v.delete();
        v.erase(true);
        assertEquals(ERASED, v.getState());
    }

    @Test
    @DisplayName("ТК-05 Видалення закритої вакансії (T2, T3, T7, T9)")
    void tk05_deleteClosed() {
        Vacancy v = freelanceDraft();
        v.publish(recruiter);
        v.close(recruiter);
        assertEquals(CLOSED, v.getState());
        v.delete();
        v.erase(true);
        assertEquals(ERASED, v.getState());
    }

    @Test
    @DisplayName("ТК-06 Глибока історія: відновлення в «Закрита» (T3, T7, T8, T9)")
    void tk06_deepHistoryClosed() {
        Vacancy v = driveTo(CLOSED);
        v.delete();
        v.restore();
        assertEquals(CLOSED, v.getState(), "H*: стан «Закрита», а не початковий підстан «Відкрита»");
        v.delete();
        v.erase(true);
        assertEquals(ERASED, v.getState());
    }

    @Test
    @DisplayName("ТК-07 Повторне відкриття закритої вакансії (T3, T5, T7, T9)")
    void tk07_reopenClosed() {
        Vacancy v = driveTo(CLOSED);
        clock.advance(Duration.ofDays(10));
        Instant t1 = clock.instant();
        v.extend();
        assertEquals(OPEN, v.getState());
        assertEquals(t1.plus(Duration.ofDays(60)), v.getValidUntil());
        v.delete();
        v.erase(true);
        assertEquals(ERASED, v.getState());
    }

    @Test
    @DisplayName("ТК-08 Прострочення й видалення (T2, T4, T7, T9)")
    void tk08_expireAndDelete() {
        Vacancy v = freelanceDraft();
        v.publish(recruiter);
        clock.set(T0.plus(Duration.ofDays(60)));
        assertEquals(1, Vacancy.closeExpired(company.getVacancies()));
        assertEquals(EXPIRED, v.getState());
        v.delete();
        v.erase(true);
        assertEquals(ERASED, v.getState());
    }

    @Test
    @DisplayName("ТК-09 Глибока історія: відновлення в «Прострочена» (T4, T7, T8, T9)")
    void tk09_deepHistoryExpired() {
        Vacancy v = driveTo(EXPIRED);
        v.delete();
        v.restore();
        assertEquals(EXPIRED, v.getState());
        v.delete();
        v.erase(true);
        assertEquals(ERASED, v.getState());
    }

    @Test
    @DisplayName("ТК-10 Продовження простроченої вакансії (T4, T6, T7, T9)")
    void tk10_extendExpired() {
        Vacancy v = driveTo(EXPIRED);
        clock.advance(Duration.ofDays(2));
        Instant t2 = clock.instant();
        v.extend();
        assertEquals(OPEN, v.getState());
        assertEquals(t2.plus(Duration.ofDays(60)), v.getValidUntil());
        v.delete();
        v.erase(true);
        assertEquals(ERASED, v.getState());
    }

    // ---------- граничні значення охоронних умов ----------

    @Test
    @DisplayName("ТК-11 T2: опис рівно 80 символів — перехід виконано")
    void tk11_descriptionExactly80() {
        Vacancy v = jobDraft(80, true);
        v.publish(recruiter);
        assertEquals(OPEN, v.getState());
        assertEquals(T0.plus(Duration.ofDays(60)), v.getValidUntil());
    }

    @Test
    @DisplayName("ТК-12 T2: опис 79 символів — подію відхилено («опис закороткий»)")
    void tk12_description79() {
        Vacancy v = jobDraft(79, true);
        var e = assertThrows(TransitionRejectedException.class, () -> v.publish(recruiter));
        assertEquals("опис закороткий", e.getReason());
        assertEquals(DRAFT, v.getState());
        assertNull(v.getValidUntil());
    }

    @Test
    @DisplayName("ТК-13 T2: опис 81 символ — перехід виконано")
    void tk13_description81() {
        Vacancy v = jobDraft(81, true);
        v.publish(recruiter);
        assertEquals(OPEN, v.getState());
    }

    @Test
    @DisplayName("ТК-14 T2: робота без оплати — подію відхилено («потрібна оплата»)")
    void tk14_jobWithoutPay() {
        Vacancy v = jobDraft(200, false);
        var e = assertThrows(TransitionRejectedException.class, () -> v.publish(recruiter));
        assertEquals("потрібна оплата", e.getReason());
        assertEquals(DRAFT, v.getState());
    }

    /** Відкрита вакансія з дійснаДо = заданий момент (публікація за 60 днів до нього). */
    private Vacancy openUntil(Instant validUntil) {
        clock.set(validUntil.minus(Vacancy.VALIDITY));
        Vacancy v = freelanceDraft();
        v.publish(recruiter);
        assertEquals(validUntil, v.getValidUntil());
        return v;
    }

    private static final Instant RUN = MutableClock.at(2026, 12, 1, 3, 30, 0);

    @Test
    @DisplayName("ТК-15 T4: термін минає рівно зараз — «Прострочена», автору сповіщення")
    void tk15_expiresExactlyNow() {
        Vacancy v = openUntil(MutableClock.at(2026, 12, 1, 3, 30, 0));
        clock.set(RUN);
        assertEquals(1, Vacancy.closeExpired(company.getVacancies()));
        assertEquals(EXPIRED, v.getState());
        assertEquals(List.of("u1:" + NotificationType.VACANCY_EXPIRED), notifier.sent);
    }

    @Test
    @DisplayName("ТК-16 T4: до кінця терміну 1 с — перехід не виконано, сповіщення немає")
    void tk16_oneSecondLeft() {
        Vacancy v = openUntil(MutableClock.at(2026, 12, 1, 3, 30, 1));
        clock.set(RUN);
        assertEquals(0, Vacancy.closeExpired(company.getVacancies()));
        assertThrows(TransitionRejectedException.class, v::closeIfExpired, "умова T4 хибна — подію відхилено");
        assertEquals(OPEN, v.getState());
        assertTrue(notifier.sent.isEmpty());
    }

    @Test
    @DisplayName("ТК-17 T4: термін минув 1 с тому — «Прострочена»")
    void tk17_oneSecondPast() {
        Vacancy v = openUntil(MutableClock.at(2026, 12, 1, 3, 29, 59));
        clock.set(RUN);
        assertEquals(1, Vacancy.closeExpired(company.getVacancies()));
        assertEquals(EXPIRED, v.getState());
    }

    /** Відкрита вакансія, видалена в заданий момент. */
    private Vacancy deletedAt(Instant when) {
        Vacancy v = freelanceDraft();
        v.publish(recruiter);
        clock.set(when);
        v.delete();
        return v;
    }

    private static final Instant ERASE_RUN = MutableClock.at(2026, 12, 1, 3, 0, 0);

    @Test
    @DisplayName("ТК-18 T9: у кошику рівно 60 днів, планувальник — стерто")
    void tk18_trashExactly60Days() {
        Vacancy v = deletedAt(MutableClock.at(2026, 10, 2, 3, 0, 0));
        clock.set(ERASE_RUN);
        v.erase(false);
        assertEquals(ERASED, v.getState());
        assertEquals(1, trash.deleted, "видалитиКопію() викликано");
    }

    @Test
    @DisplayName("ТК-19 T9: у кошику 60 днів без 1 с — перехід не виконано, копія збережена")
    void tk19_trashOneSecondShort() {
        Vacancy v = deletedAt(MutableClock.at(2026, 10, 2, 3, 0, 1));
        clock.set(ERASE_RUN);
        assertThrows(TransitionRejectedException.class, () -> v.erase(false));
        assertEquals(TRASH, v.getState());
        assertEquals(0, trash.deleted, "видалитиКопію() не викликано");
    }

    @Test
    @DisplayName("ТК-20 T9: у кошику 60 днів і 1 с — стерто")
    void tk20_trashOneSecondOver() {
        Vacancy v = deletedAt(MutableClock.at(2026, 10, 2, 2, 59, 59));
        clock.set(ERASE_RUN);
        v.erase(false);
        assertEquals(ERASED, v.getState());
    }

    // ---------- приховані шляхи, обрані за ризиком ----------

    @Test
    @DisplayName("ТК-21 Закриття чернетки — подію відхилено, дату закриття не встановлено")
    void tk21_closeDraft() {
        Vacancy v = driveTo(DRAFT);
        assertThrows(TransitionRejectedException.class, () -> v.close(recruiter));
        assertEquals(DRAFT, v.getState());
        assertNull(v.getClosedAt());
    }

    @Test
    @DisplayName("ТК-22 Закриття простроченої вакансії — подію відхилено")
    void tk22_closeExpired() {
        Vacancy v = driveTo(EXPIRED);
        assertThrows(TransitionRejectedException.class, () -> v.close(recruiter));
        assertEquals(EXPIRED, v.getState());
    }

    @Test
    @DisplayName("ТК-23 Планувальник і закрита вакансія з минулим терміном — стан не змінився")
    void tk23_schedulerSkipsClosed() {
        Vacancy v = driveTo(CLOSED);
        clock.advance(Duration.ofDays(61));
        assertTrue(v.getValidUntil().isBefore(clock.instant()));
        assertEquals(0, Vacancy.closeExpired(company.getVacancies()));
        assertEquals(CLOSED, v.getState());
        assertTrue(notifier.sent.isEmpty(), "сповіщення про прострочення немає");
    }

    @Test
    @DisplayName("ТК-24 Публікація вакансії з кошика — подію відхилено, entry/exit не виконувалися")
    void tk24_publishFromTrash() {
        Vacancy v = driveTo(TRASH);
        assertEquals(1, trash.saved);
        assertThrows(TransitionRejectedException.class, () -> v.publish(recruiter));
        assertEquals(TRASH, v.getState());
        assertEquals(1, trash.saved);
        assertEquals(0, trash.deleted);
    }

    @Test
    @DisplayName("ТК-25 Продовження чернетки — подію відхилено, дійснаДо = ∅")
    void tk25_extendDraft() {
        Vacancy v = driveTo(DRAFT);
        assertThrows(TransitionRejectedException.class, v::extend);
        assertEquals(DRAFT, v.getState());
        assertNull(v.getValidUntil());
    }

    @Test
    @DisplayName("ТК-26 I1: продовження відкритої вакансії — стан той самий, дійснаДо = t3 + 60 днів")
    void tk26_internalTransition() {
        Vacancy v = driveTo(OPEN);
        clock.set(v.getValidUntil().minus(Duration.ofDays(5)));   // дійснаДо = зараз + 5 днів
        Instant t3 = clock.instant();
        v.extend();
        assertEquals(OPEN, v.getState());
        assertEquals(t3.plus(Duration.ofDays(60)), v.getValidUntil());
        assertEquals(0, trash.saved);
        assertEquals(0, trash.deleted);
        assertNull(v.getClosedAt());
    }

    // ---------- усі приховані шляхи ----------

    /** Зайняті клітинки таблиці «стан × подія» (Лаб. 10, розд. 4.2): T2–T9 та I1. */
    static final Map<VacancyState, Set<VacancyEvent>> ALLOWED = Map.of(
            DRAFT, EnumSet.of(PUBLISH, DELETE),
            OPEN, EnumSet.of(CLOSE, CLOSE_EXPIRED, EXTEND, DELETE),
            CLOSED, EnumSet.of(EXTEND, DELETE),
            EXPIRED, EnumSet.of(EXTEND, DELETE),
            TRASH, EnumSet.of(RESTORE, ERASE));

    static Stream<Arguments> sneakPaths() {
        return ALLOWED.keySet().stream().sorted()
                .flatMap(s -> EnumSet.complementOf(EnumSet.copyOf(ALLOWED.get(s))).stream()
                        .map(e -> Arguments.of(s, e)));
    }

    @Test
    @DisplayName("Таблиця «стан × подія»: 35 клітинок, 12 переходів, 23 приховані шляхи")
    void sneakPathCount() {
        assertEquals(23, sneakPaths().count());
    }

    @ParameterizedTest(name = "Прихований шлях: {1} у стані {0} відхиляється")
    @MethodSource("sneakPaths")
    void sneakPathIsRejected(VacancyState state, VacancyEvent event) {
        Vacancy v = driveTo(state);
        Instant validUntil = v.getValidUntil();
        Instant closedAt = v.getClosedAt();
        int saved = trash.saved, deleted = trash.deleted, sent = notifier.sent.size();

        var e = assertThrows(TransitionRejectedException.class, () -> v.fire(event, recruiter));

        assertEquals(event, e.getEvent());
        assertEquals(state, v.getState());
        assertEquals(validUntil, v.getValidUntil());
        assertEquals(closedAt, v.getClosedAt());
        assertEquals(saved, trash.saved, "entry «Кошика» не викликалася");
        assertEquals(deleted, trash.deleted, "exit «Кошика» не викликалася");
        assertEquals(sent, notifier.sent.size(), "сповіщень немає");
    }
}
