package ua.ztu.mapz.searchtalent.app;

import ua.ztu.mapz.searchtalent.content.Project;
import ua.ztu.mapz.searchtalent.hiring.Company;
import ua.ztu.mapz.searchtalent.hiring.CompanyRole;
import ua.ztu.mapz.searchtalent.hiring.Vacancy;
import ua.ztu.mapz.searchtalent.hiring.VacancyEvent;
import ua.ztu.mapz.searchtalent.hiring.VacancyKind;
import ua.ztu.mapz.searchtalent.hiring.VacancyState;
import ua.ztu.mapz.searchtalent.profiles.Skill;
import ua.ztu.mapz.searchtalent.profiles.User;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Доступ до даних застосунку (пакет {@code app}, AGENTS.md): реєстр користувачів, проєктів і компаній
 * у пам'яті. Вакансії й відгуки зберігає сама компанія (композиції діаграми класів), тут лише пошук за id.
 * Журнал переходів — {@link VacancyEventLog} (у пам'яті або PostgreSQL).
 */
public class HiringStore {
    private static final Pattern SLUG = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");

    private final DemoClock clock;
    private final Inbox inbox;
    private final InMemoryTrashCopyStore trash = new InMemoryTrashCopyStore();
    private final VacancyEventLog log;
    private final Map<String, User> users = new LinkedHashMap<>();
    private final Set<String> admins = new LinkedHashSet<>();
    private final Map<String, List<Project>> projects = new LinkedHashMap<>();
    private final Map<String, Company> companies = new LinkedHashMap<>();
    private int projectSeq;

    public HiringStore(Clock baseClock, VacancyEventLog log) {
        this.clock = new DemoClock(baseClock);
        this.inbox = new Inbox(clock);
        this.log = log;
    }

    // ---------- користувачі й проєкти (модулі «Профілі», «Контент» — лише те, що потрібно найму) ----------

    public User addUser(String id, String name, boolean admin) {
        User u = new User(id, name);
        users.put(id, u);
        if (admin) admins.add(id);
        return u;
    }

    public Project addProject(User author, String title, String description) {
        Project p = new Project("p" + (++projectSeq), author, title, description, clock);
        p.publish();
        projects.computeIfAbsent(author.getId(), k -> new ArrayList<>()).add(p);
        return p;
    }

    public Optional<User> user(String id) { return Optional.ofNullable(id == null ? null : users.get(id)); }
    public List<User> users() { return List.copyOf(users.values()); }
    public boolean isAdmin(User u) { return admins.contains(u.getId()); }
    public List<Project> projectsOf(User u) { return List.copyOf(projects.getOrDefault(u.getId(), List.of())); }

    public Optional<Project> project(String id) {
        return projects.values().stream().flatMap(List::stream).filter(p -> p.getId().equals(id)).findFirst();
    }

    // ---------- компанії й вакансії ----------

    /** UC32: створити сторінку компанії; користувач стає власником (конструктор {@link Company}). */
    public Company createCompany(User owner, String slug, String name, String type) {
        if (slug == null || !SLUG.matcher(slug).matches()) {
            throw new IllegalArgumentException("Slug - латинські літери, цифри й дефіси (наприклад, my-company)");
        }
        if (companies.containsKey(slug)) throw new IllegalArgumentException("Компанія зі slug «" + slug + "» вже існує");
        Company c = new Company(slug, name, type, owner, clock);
        c.setNotifier(inbox);
        c.setTrashCopyStore(trash);
        companies.put(slug, c);
        return c;
    }

    public Optional<Company> company(String slug) { return Optional.ofNullable(companies.get(slug)); }
    public List<Company> companies() { return List.copyOf(companies.values()); }

    public List<Vacancy> vacancies() {
        return companies.values().stream().flatMap(c -> c.getVacancies().stream()).toList();
    }

    public Optional<Vacancy> vacancy(String id) {
        return vacancies().stream().filter(v -> v.getId().equals(id)).findFirst();
    }

    /**
     * Подія діаграми станів від імені виконавця з записом у журнал. T9 «стерти» — з охоронною умовою
     * [адміністратор ∨ минуло 60 днів]: адміністратор платформи стирає будь-коли.
     */
    public void fire(Vacancy v, VacancyEvent event, User actor) {
        String id = v.getId();
        switch (event) {
            case ERASE -> v.erase(isAdmin(actor));
            case CLOSE_EXPIRED -> v.closeIfExpired();
            default -> v.fire(event, actor);
        }
        log.append(id, event.name(), v.getState().name());
    }

    /** UC41 → UC42: щоденний запуск планувальника, T4 для прострочених вакансій. */
    public int runDailyMaintenance() {
        List<Vacancy> open = vacancies().stream().filter(v -> v.getState() == VacancyState.OPEN).toList();
        int count = Vacancy.closeExpired(open);
        for (Vacancy v : open) {
            if (v.getState() == VacancyState.EXPIRED) log.append(v.getId(), VacancyEvent.CLOSE_EXPIRED.name(), v.getState().name());
        }
        return count;
    }

    /** T1: вакансію створено чернеткою — перший запис журналу. */
    public void recordCreated(Vacancy v) { log.append(v.getId(), "CREATE", v.getState().name()); }

    public List<String> history(String vacancyId) { return log.history(vacancyId); }
    public boolean hasTrashCopy(String vacancyId) { return trash.hasCopy(vacancyId); }
    public DemoClock clock() { return clock; }
    public Inbox inbox() { return inbox; }

    // ---------- демонстраційні дані ----------

    /** Початкові дані для показу: дві компанії, вакансії в різних станах, відгук і вакансія на модерації. */
    public static HiringStore demo(Clock baseClock, VacancyEventLog log) {
        HiringStore s = new HiringStore(baseClock, log);
        User olena = s.addUser("u-olena", "Олена Коваль", false);
        User andrii = s.addUser("u-andrii", "Андрій Мельник", false);
        User maria = s.addUser("u-maria", "Марія Шевченко", false);
        User ivan = s.addUser("u-ivan", "Іван Бондар", false);
        s.addUser("u-admin", "Адміністратор платформи", true);

        Project mPortfolio = s.addProject(maria, "Сервіс бронювання переговорних",
                "Spring Boot, PostgreSQL, інтеграційні тести на Testcontainers.");
        Project mBot = s.addProject(maria, "Telegram-бот розкладу занять", "Java 21, планувальник, 1200 активних користувачів.");
        s.addProject(maria, "Аналіз продажів кав'ярні", "Python, pandas, дашборд у Metabase.");
        s.addProject(ivan, "Інтернет-магазин книжок", "React, TypeScript, Next.js, оплата LiqPay.");
        s.addProject(ivan, "Парсер вакансій", "Python, BeautifulSoup, експорт у Google Sheets.");

        Company techno = s.createCompany(olena, "techno-sfera", "Техно Сфера", "product");
        techno.verifyByDomain(techno.requestDomainVerification());
        techno.inviteMember(andrii, CompanyRole.RECRUITER).accept();

        Vacancy java = s.draft(techno, olena, "Java-розробник (Middle)", VacancyKind.JOB, 2000, 3000,
                "Розвиваємо платформу бронювання для мереж коворкінгів: Java 21, Spring Boot, PostgreSQL. "
                        + "Код-рев'ю, автотести й чергування без нічних дзвінків. Віддалено або офіс у Житомирі.",
                "Java", "Spring", "PostgreSQL");
        s.fire(java, VacancyEvent.PUBLISH, olena);
        Vacancy qa = s.draft(techno, andrii, "Стажування: QA-інженер", VacancyKind.INTERNSHIP, 500, 700,
                "Тримісячне оплачуване стажування з ручного й автоматизованого тестування. Ментор, JUnit, "
                        + "Postman, робота в команді продукту. Після стажування - пропозиція роботи найкращим.",
                "Testing", "JUnit");
        s.fire(qa, VacancyEvent.PUBLISH, andrii);
        Vacancy front = s.draft(techno, andrii, "Frontend-розробник (React)", VacancyKind.FREELANCE, null, null,
                "Проєктна робота на 2–3 місяці: перенесення кабінету клієнта на React і TypeScript, "
                        + "адаптивна верстка, інтеграція з REST API. Оплата за етапами, обговорюється.",
                "React", "TypeScript");
        s.fire(front, VacancyEvent.PUBLISH, andrii);
        s.draft(techno, olena, "Data-аналітик", VacancyKind.JOB, null, null,
                "Чернетка: дописати опис і вказати оплату.", "SQL");
        Vacancy devops = s.draft(techno, olena, "DevOps-інженер", VacancyKind.JOB, 2500, 3500,
                "Підтримка CI/CD у GitLab, Kubernetes і моніторинг. Вакансію вже закрито: команду зібрано, "
                        + "але її можна продовжити, якщо знову знадобиться людина.",
                "GitLab", "Kubernetes");
        s.fire(devops, VacancyEvent.PUBLISH, olena);
        s.fire(devops, VacancyEvent.CLOSE, olena);

        Company kodLab = s.createCompany(ivan, "kod-lab", "Код Лаб", "outsourcing");
        Vacancy python = s.draft(kodLab, ivan, "Python-розробник", VacancyKind.JOB, 1500, 2200,
                "Шукаємо розробника на проєкти автоматизації: парсери, інтеграції з API, звіти. "
                        + "Компанія молода й ще не верифікована, тому вакансію спершу перевіряє модератор.",
                "Python");
        s.fire(python, VacancyEvent.PUBLISH, ivan);     // компанія не верифікована → under_review (UC34, А1)

        java.apply(maria, "Добрий день! Маю досвід зі Spring Boot і PostgreSQL, додаю два проєкти.",
                List.of(mPortfolio, mBot));
        return s;
    }

    private Vacancy draft(Company c, User author, String title, VacancyKind kind, Integer payFrom, Integer payTo,
                          String description, String... skills) {
        Vacancy v = c.createVacancy(author, title, kind);
        v.setDescription(description);
        v.setPay(payFrom, payTo);
        for (String sk : skills) v.addSkill(new Skill(sk));
        recordCreated(v);
        return v;
    }
}
