package ua.ztu.mapz.searchtalent.hiring;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ua.ztu.mapz.searchtalent.MutableClock;
import ua.ztu.mapz.searchtalent.content.Project;
import ua.ztu.mapz.searchtalent.moderation.ModerationStatus;
import ua.ztu.mapz.searchtalent.profiles.SavedSearch;
import ua.ztu.mapz.searchtalent.profiles.Skill;
import ua.ztu.mapz.searchtalent.profiles.User;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Інваріанти й передумови Z-специфікації «Найм» (Лаб. 7) і статичної Alloy-моделі (Лаб. 8),
 * множинності діаграми класів (Лаб. 2).
 */
class HiringInvariantsTest {
    private MutableClock clock;
    private User owner;
    private User candidate;
    private Company company;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(MutableClock.at(2026, 11, 1, 10, 0, 0));
        owner = new User("u-owner", "Власник");
        candidate = new User("u-cand", "Кандидат");
        company = new Company("acme", "Acme", "product", owner, clock);
        company.verifyByDomain(company.requestDomainVerification());
    }

    private Vacancy openVacancy() {
        Vacancy v = company.createVacancy(owner, "QA-інженер", VacancyKind.FREELANCE);
        v.setDescription("Тестування веб-застосунку: ручні й автоматизовані тести, звіти про дефекти, участь у плануванні релізів.");
        v.publish(owner);
        return v;
    }

    private Project projectOf(User author, String title) {
        return new Project(title, author, title, "Опис проєкту", clock);
    }

    private ApplyRejection rejection(Runnable r) {
        return assertThrows(ApplicationRejectedException.class, r::run).getReason();
    }

    @Test
    @DisplayName("Інв-1 (Z «Вакансії»): дійснаДо визначено тоді й лише тоді, коли статус ≠ чернетка")
    void validUntilDefinedIffNotDraft() {
        Vacancy v = company.createVacancy(owner, "QA", VacancyKind.FREELANCE);
        v.setDescription("x".repeat(100));
        assertNull(v.getValidUntil());
        v.publish(owner);
        assertNotNull(v.getValidUntil());
        v.close(owner);
        assertNotNull(v.getValidUntil());
    }

    @Test
    @DisplayName("Інв-2 (Z «ОпублікуватиВакансію»): публікує лише член команди; вакансія неверифікованої компанії не схвалена")
    void publishPreconditions() {
        Company unverified = new Company("new", "New", "startup", owner, clock);
        Vacancy v = unverified.createVacancy(owner, "Дизайнер", VacancyKind.COLLABORATION);
        v.setDescription("y".repeat(100));
        assertThrows(IllegalArgumentException.class, () -> v.publish(candidate));
        assertEquals(VacancyState.DRAFT, v.getState());
        v.publish(owner);
        assertFalse(v.isApproved());
        assertEquals(ModerationStatus.UNDER_REVIEW, v.getModerationStatus());
        assertThrows(IllegalArgumentException.class, () -> company.createVacancy(candidate, "X", VacancyKind.JOB));
    }

    @Test
    @DisplayName("Інв-3 (Z «ВідгукнутисяПовна»): відгук лише на відкриту схвалену вакансію, не на вакансію своєї компанії, один раз")
    void applyPreconditions() {
        Vacancy v = openVacancy();
        Project own = projectOf(owner, "Власний");
        Project p = projectOf(candidate, "Портфоліо");

        assertEquals(ApplyRejection.OWN_COMPANY, rejection(() -> v.apply(owner, "", List.of(own))));
        VacancyApplication a = v.apply(candidate, "Привіт", List.of(p));
        assertEquals(ApplicationStatus.NEW, a.getStatus());
        assertEquals(ApplyRejection.ALREADY_APPLIED, rejection(() -> v.apply(candidate, "", List.of(p))));

        v.close(owner);
        User other = new User("u-2", "Інший");
        assertEquals(ApplyRejection.VACANCY_NOT_OPEN,
                rejection(() -> v.apply(other, "", List.of(projectOf(other, "П")))));
        assertEquals(1, v.getApplications().size(), "схеми помилок не змінюють стан (ΞНайм)");
    }

    @Test
    @DisplayName("Інв-4 (Z «Відгуки», Alloy П6): від 1 до 3 власних проєктів; відкликаний відгук без вкладень")
    void applicationProjects() {
        Vacancy v = openVacancy();
        User other = new User("u-2", "Інший");
        assertEquals(ApplyRejection.INVALID_PROJECTS, rejection(() -> v.apply(candidate, "", List.of())));
        assertEquals(ApplyRejection.INVALID_PROJECTS, rejection(() -> v.apply(candidate, "",
                List.of(projectOf(candidate, "1"), projectOf(candidate, "2"), projectOf(candidate, "3"), projectOf(candidate, "4")))));
        assertEquals(ApplyRejection.INVALID_PROJECTS, rejection(() -> v.apply(candidate, "", List.of(projectOf(other, "Чужий")))));

        VacancyApplication a = v.apply(candidate, "", List.of(projectOf(candidate, "1"), projectOf(candidate, "2")));
        assertEquals(2, a.getProjects().size());
        a.withdraw();
        assertEquals(ApplicationStatus.WITHDRAWN, a.getStatus());
        assertTrue(a.getProjects().isEmpty());
        assertThrows(IllegalStateException.class, a::withdraw);
        assertThrows(IllegalStateException.class, () -> a.changeStatus(ApplicationStatus.SHORTLISTED));
    }

    @Test
    @DisplayName("Інв-5 (Z «Відгукнутися»): після спливу терміну дійснаДо відгукнутися не можна, хоч вакансія ще «Відкрита»")
    void applyAfterValidUntil() {
        Vacancy v = openVacancy();
        clock.advance(Vacancy.VALIDITY);
        assertEquals(VacancyState.OPEN, v.getState());
        assertEquals(ApplyRejection.VACANCY_NOT_OPEN,
                rejection(() -> v.apply(candidate, "", List.of(projectOf(candidate, "1")))));
    }

    @Test
    @DisplayName("Інв-6 (Alloy, Лаб. 2): у команді є власник, користувач у команді один раз, не більше 25 учасників")
    void teamInvariants() {
        assertEquals(CompanyRole.OWNER, company.team().get(0).getRole());
        assertThrows(IllegalArgumentException.class, () -> company.inviteMember(owner, CompanyRole.ADMIN));
        for (int i = 2; i <= Company.MAX_TEAM; i++) {
            company.inviteMember(new User("m" + i, "Учасник " + i), CompanyRole.RECRUITER);
        }
        assertEquals(Company.MAX_TEAM, company.team().size());
        assertThrows(IllegalStateException.class, () -> company.inviteMember(new User("m26", "26"), CompanyRole.RECRUITER));
        company.team().get(1).decline();
        assertEquals(Company.MAX_TEAM - 1, company.team().size(), "відхилене запрошення звільняє місце");
    }

    @Test
    @DisplayName("Інв-7 (Лаб. 2): навичок вакансії не більше 15; проєкт — у портфоліо не більше 3 компаній")
    void multiplicities() {
        Vacancy v = openVacancy();
        for (int i = 1; i <= Vacancy.MAX_SKILLS; i++) v.addSkill(new Skill("skill" + i));
        assertThrows(IllegalStateException.class, () -> v.addSkill(new Skill("skill16")));

        Project p = projectOf(owner, "Спільний");
        for (int i = 1; i <= Project.MAX_COMPANIES; i++) {
            new Company("c" + i, "C" + i, "agency", owner, clock).addProject(p);
        }
        Company fourth = new Company("c4", "C4", "agency", owner, clock);
        assertThrows(IllegalStateException.class, () -> fourth.addProject(p));
    }

    @Test
    @DisplayName("Асоціація «надсилає»: збережений пошук добирає лише відкриті схвалені вакансії за фільтрами")
    void savedSearchMatches() {
        Vacancy v = openVacancy();
        v.addSkill(new Skill("Selenium"));
        var search = new SavedSearch(candidate, "QA", "jobs", Map.of("kind", "freelance", "skill", "selenium"), true);
        assertTrue(v.matches(search));
        assertEquals("/jobs?", search.buildLink().substring(0, 6));
        v.close(owner);
        assertFalse(v.matches(search));
    }

    @Test
    @DisplayName("T2 (Лаб. 10, розд. 5): простийТекст(опис) — опис зберігається HTML-розміткою, знімаються лише теги")
    void plainTextIsHtmlWithoutTags() {
        String text80 = "Шукаємо C# та C++ розробника для snake_case; 5 * 8 = 40 годин на тиждень #remote";
        assertEquals(80, text80.length());
        Vacancy v = company.createVacancy(owner, "Розробник", VacancyKind.JOB);
        v.setDescription("<p><strong>" + text80.substring(0, 40) + "</strong>" + text80.substring(40) + "</p>");
        v.setPay(1000, null);
        v.publish(owner);
        assertEquals(VacancyState.OPEN, v.getState());
    }

    @Test
    @DisplayName("перевіритиНаШахрайство(): лише вимога до кандидата заплатити чи перейти в месенджер")
    void fraudCheckOnlyDemands() {
        Vacancy bot = company.createVacancy(owner, "Розробник Telegram-ботів", VacancyKind.FREELANCE);
        bot.setDescription("Потрібна інтеграція з Telegram Bot API і WhatsApp Business; передоплата фрилансеру 30%.");
        assertFalse(bot.checkForFraud(), "згадка месенджера чи передоплата фрилансеру — не шахрайство");

        Vacancy negated = company.createVacancy(owner, "Стажист", VacancyKind.INTERNSHIP);
        negated.setDescription("Ми ніколи не просимо оплатити навчання чи внести депозит.");
        assertFalse(negated.checkForFraud(), "заперечення перед збігом");

        for (String scam : List.of("Внесіть депозит 500 грн перед стартом.", "Для участі сплатіть за реєстрацію.",
                "Деталі — напишіть нам у вайбер.")) {
            Vacancy v = company.createVacancy(owner, "Оператор", VacancyKind.FREELANCE);
            v.setDescription(scam);
            assertTrue(v.checkForFraud(), scam);
        }
    }

    @Test
    @DisplayName("Модерований: вакансія неверифікованої компанії відкривається для відгуків лише після рішення модератора")
    void moderatorApprovesVacancy() {
        Company unverified = new Company("new", "New", "startup", owner, clock);
        Vacancy v = unverified.createVacancy(owner, "Дизайнер", VacancyKind.COLLABORATION);
        v.setDescription("y".repeat(100));
        v.publish(owner);
        assertEquals(ApplyRejection.VACANCY_NOT_OPEN, rejection(() -> v.apply(candidate, "", List.of(projectOf(candidate, "1")))));
        v.applyDecision(ModerationStatus.APPROVED, "перевірено");
        assertEquals(1, v.apply(candidate, "", List.of(projectOf(candidate, "1"))).getVacancy().getApplications().size());
        assertEquals("u-owner", v.ownerId());
        assertEquals("vacancy", v.objectType());
    }

    @Test
    @DisplayName("Редагування: шахрайський текст після публікації не обходить модерацію; у кошику вакансію не редагують")
    void editAfterPublishIsScreened() {
        Vacancy v = openVacancy();
        v.close(owner);
        v.setDescription("Щоб продовжити співпрацю, внесіть депозит 500 грн. Решту умов обговоримо особисто.");
        v.extend();
        assertEquals(VacancyState.OPEN, v.getState());
        assertFalse(v.isApproved(), "змінений текст перевірено на шахрайство");
        v.delete();
        assertThrows(IllegalStateException.class, () -> v.setDescription("нове"));
        assertThrows(IllegalStateException.class, () -> v.setPay(1, 2));
    }

    @Test
    @DisplayName("Перевірка на шахрайство: вимога оплатити навчання — вакансія чекає модератора")
    void fraudCheck() {
        Vacancy v = company.createVacancy(owner, "Оператор", VacancyKind.FREELANCE);
        v.setDescription("Робота з дому. Для початку оплатіть навчання за матеріалами, а деталі пишіть у Telegram. "
                + "Графік вільний.");
        assertTrue(v.checkForFraud());
        v.publish(owner);
        assertEquals(ModerationStatus.UNDER_REVIEW, v.getModerationStatus());
        clock.advance(Duration.ofDays(1));
        assertEquals(ApplyRejection.VACANCY_NOT_OPEN,
                rejection(() -> v.apply(candidate, "", List.of(projectOf(candidate, "1")))));
    }
}
