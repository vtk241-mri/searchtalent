package ua.ztu.mapz.searchtalent.hiring;

import ua.ztu.mapz.searchtalent.content.Project;
import ua.ztu.mapz.searchtalent.moderation.ModerationStatus;
import ua.ztu.mapz.searchtalent.moderation.Moderated;
import ua.ztu.mapz.searchtalent.notifications.NotificationType;
import ua.ztu.mapz.searchtalent.profiles.SavedSearch;
import ua.ztu.mapz.searchtalent.profiles.Skill;
import ua.ztu.mapz.searchtalent.profiles.User;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Клас «Вакансія» (Лаб. 2, рис. 4) з поведінкою за діаграмою станів (Лаб. 5, нумерація переходів Лаб. 10)
 * і передумовами Z-специфікації «Найм» (Лаб. 7).
 *
 * <p>Стан «Кошик» позначає {@code deletedAt ≠ null}; поле {@code status} у кошику не змінюється і саме
 * є пам'яттю псевдостану глибокої історії H* (як у динамічній Alloy-моделі Лаб. 8: «Кошик → H*, стан не змінюється»).
 */
public class Vacancy implements Moderated {
    /** термінДії = 60 (Z, Лаб. 7). */
    public static final Duration VALIDITY = Duration.ofDays(60);
    /** T9 [минуло 60 днів]. */
    public static final Duration TRASH_RETENTION = Duration.ofDays(60);
    /** T2 [вакансія заповнена], перший кон'юнкт (Лаб. 10, розд. 5). */
    public static final int MIN_DESCRIPTION_LENGTH = 80;
    /** Вакансія "0..*" o-- "0..15" Навичка. */
    public static final int MAX_SKILLS = 15;
    /** максПроєктів = 3 (Z, Лаб. 7). */
    public static final int MAX_PROJECTS = 3;

    private static final String VERBS = "(?:оплатіть|оплатите|сплатіть|сплатите|заплатіть|заплатите|внесіть|внесите"
            + "|(?:потрібно|необхідно|треба|слід)\\s+(?:оплатити|сплатити|заплатити|внести))";
    private static final String OBJECTS = "(?:за\\s+)?(?:навчання|стажування|реєстрацію|анкету|матеріали|обладнання"
            + "|внесок|депозит|страховку)";
    private static final String MESSENGERS = "(?:телеграм\\p{L}*|telegram|тг|вайбер\\p{L}*|viber|ватсап\\p{L}*|whatsapp)";
    private static final List<Pattern> SCAM_PATTERNS = List.of(
            Pattern.compile("(?<!\\p{L})" + VERBS + "\\s+" + OBJECTS + "(?!\\p{L})"),
            Pattern.compile("(?<!\\p{L})(?:страхов\\p{L}*|гарантійн\\p{L}*)\\s+внесок(?!\\p{L})"),
            Pattern.compile("(?<!\\p{L})(?:пиш(?:іть|и)|напиш(?:іть|и))\\s+(?:нам\\s+|мені\\s+)?(?:в|у|на)\\s+" + MESSENGERS + "(?!\\p{L})"),
            Pattern.compile("(?<!\\p{L})(?:registration|training|application|onboarding)\\s+fee(?!\\p{L})"),
            Pattern.compile("(?<!\\p{L})(?:pay|send)\\s+(?:a\\s+|the\\s+|an\\s+)?(?:fee|deposit|upfront)(?!\\p{L})"),
            Pattern.compile("(?<!\\p{L})(?:write|message|text|contact)\\s+(?:to\\s+)?(?:me|us)\\s+(?:on|in|via)\\s+" + MESSENGERS + "(?!\\p{L})"));
    /** Заперечення за кілька слів до збігу: «не», «ніколи», «без», «no», «never»… */
    private static final Pattern NEGATION_BEFORE =
            Pattern.compile("(?<!\\p{L})(?:no|not|never|без|не|ні|ніколи)(?!\\p{L})(?:\\s+\\p{L}+){0,4}\\s*$");

    private final String id;
    private final Company company;
    private final User author;
    private String title;
    private final VacancyKind kind;
    private Integer payFrom;
    private Integer payTo;
    private String description = "";
    private VacancyStatus status = VacancyStatus.DRAFT;   // T1: початковий підстан — Чернетка
    private Instant validUntil;                           // дійснаДо [0..1]
    private Instant closedAt;
    private Instant deletedAt;                            // ≠ null ⇔ стан «Кошик»
    private boolean erased;                               // кінцевий стан
    private ModerationStatus moderationStatus = ModerationStatus.APPROVED;
    private final List<VacancyApplication> applications = new ArrayList<>();
    private final List<Skill> skills = new ArrayList<>();

    Vacancy(Company company, String id, User author, String title, VacancyKind kind) {
        this.company = Objects.requireNonNull(company);
        this.id = Objects.requireNonNull(id);
        this.author = Objects.requireNonNull(author, "автор");
        this.kind = Objects.requireNonNull(kind, "вид");
        setTitle(title);
    }

    // ---------- переходи діаграми станів ----------

    /**
     * T2 опублікувати() [вакансія заповнена] / дійснаДо := зараз + 60 днів: Чернетка → Відкрита.
     * Охоронна умова (Лаб. 10, розд. 5): довжина(простийТекст(опис)) ≥ 80 ∧ (вид ∉ {робота, стажування} ∨ оплата ≠ ∅).
     * Передумови Z «ОпублікуватиВакансію»: виконавець — член команди; вакансія неверифікованої компанії не схвалена.
     */
    public void publish(User actor) {
        require(VacancyEvent.PUBLISH, VacancyState.DRAFT);
        requireTeamMember(actor);
        if (plainTextLength(description) < MIN_DESCRIPTION_LENGTH) {
            throw new TransitionRejectedException(getState(), VacancyEvent.PUBLISH, "опис закороткий");
        }
        if (kind.requiresPay() && payFrom == null && payTo == null) {
            throw new TransitionRejectedException(getState(), VacancyEvent.PUBLISH, "потрібна оплата");
        }
        status = VacancyStatus.PUBLISHED;
        validUntil = now().plus(VALIDITY);
        moderationStatus = company.isVerified() && !checkForFraud()
                ? ModerationStatus.APPROVED
                : ModerationStatus.UNDER_REVIEW;
    }

    /** T3 закрити(): Відкрита → Закрита. Передумова Z «ЗакритиВакансію»: виконавець — член команди. */
    public void close(User actor) {
        require(VacancyEvent.CLOSE, VacancyState.OPEN);
        requireTeamMember(actor);
        status = VacancyStatus.CLOSED;
        closedAt = now();
    }

    /**
     * T4 закритиПрострочені() [дійснаДо ≤ зараз]: Відкрита → Прострочена; автору — сповіщення vacancy_expired.
     */
    public void closeIfExpired() {
        require(VacancyEvent.CLOSE_EXPIRED, VacancyState.OPEN);
        if (validUntil.isAfter(now())) {
            throw new TransitionRejectedException(getState(), VacancyEvent.CLOSE_EXPIRED, "термін дії не минув");
        }
        status = VacancyStatus.EXPIRED;
        company.notifier().notify(author.getId(), NotificationType.VACANCY_EXPIRED, id);
    }

    /**
     * {static} закритиПрострочені(): int — щоденний запуск планувальника (Z «ЗакритиПрострочені»):
     * T4 для кожної відкритої вакансії, у якої дійснаДо ≤ зараз; решту не чіпає.
     *
     * @return кількість! — скільки вакансій стали простроченими
     */
    public static int closeExpired(Collection<Vacancy> vacancies) {
        int count = 0;
        for (Vacancy v : List.copyOf(vacancies)) {
            if (v.getState() == VacancyState.OPEN && !v.validUntil.isAfter(v.now())) {
                v.closeIfExpired();
                count++;
            }
        }
        return count;
    }

    /**
     * продовжити() / дійснаДо := зараз + 60 днів:
     * I1 — внутрішній перехід стану «Відкрита» (без виходу й входу);
     * T5 — Закрита → Відкрита; T6 — Прострочена → Відкрита.
     */
    public void extend() {
        VacancyState s = require(VacancyEvent.EXTEND, VacancyState.OPEN, VacancyState.CLOSED, VacancyState.EXPIRED);
        if (s != VacancyState.OPEN) {
            status = VacancyStatus.PUBLISHED;      // T5 / T6
            closedAt = null;
        }
        validUntil = now().plus(VALIDITY);         // I1, T5, T6
    }

    /** T7 видалити(): Активна (будь-який підстан) → Кошик; entry / зберегтиКопію(). */
    public void delete() {
        require(VacancyEvent.DELETE, VacancyState.DRAFT, VacancyState.OPEN, VacancyState.CLOSED, VacancyState.EXPIRED);
        deletedAt = now();
        company.trashStore().saveCopy(this);       // entry / зберегтиКопію()
    }

    /** T8 відновити(): Кошик → H* (останній простий підстан «Активна»); exit / видалитиКопію(). */
    public void restore() {
        require(VacancyEvent.RESTORE, VacancyState.TRASH);
        company.trashStore().deleteCopy(this);     // exit / видалитиКопію()
        deletedAt = null;                          // status не змінювався — це і є H*
    }

    /**
     * T9 стерти() [адміністратор або минуло 60 днів]: Кошик → кінцевий стан; exit / видалитиКопію().
     * Уточнена умова (Лаб. 10, розд. 5): рольВиконавця = адміністратор ∨ видаленоО + 60 днів ≤ зараз.
     */
    public void erase(boolean byAdministrator) {
        require(VacancyEvent.ERASE, VacancyState.TRASH);
        if (!byAdministrator && deletedAt.plus(TRASH_RETENTION).isAfter(now())) {
            throw new TransitionRejectedException(getState(), VacancyEvent.ERASE, "у кошику менше 60 днів");
        }
        company.trashStore().deleteCopy(this);     // exit / видалитиКопію()
        erased = true;
        company.removeVacancy(this);
    }

    /** Узагальнений вхід для HTTP-застосунку й тесту прихованих шляхів. Стерти — від імені адміністратора. */
    public void fire(VacancyEvent event, User actor) {
        switch (event) {
            case PUBLISH -> publish(actor);
            case CLOSE -> close(actor);
            case CLOSE_EXPIRED -> closeIfExpired();
            case EXTEND -> extend();
            case DELETE -> delete();
            case RESTORE -> restore();
            case ERASE -> erase(true);
        }
    }

    /** Поточний простий стан діаграми станів. */
    public VacancyState getState() {
        if (erased) return VacancyState.ERASED;
        if (deletedAt != null) return VacancyState.TRASH;
        return switch (status) {
            case DRAFT -> VacancyState.DRAFT;
            case PUBLISHED -> VacancyState.OPEN;
            case CLOSED -> VacancyState.CLOSED;
            case EXPIRED -> VacancyState.EXPIRED;
        };
    }

    // ---------- відгуки (Z «Відгукнутися», «ВідгукнутисяПовна») ----------

    /**
     * Відгукнутися (Лаб. 7; у моделі — Користувач.відгукнутися(в, проєкти)). Частину композиції
     * «Вакансія 1 *-- 0..* ВідгукНаВакансію» створює ціле. Порушення передумов — схеми помилок Z.
     */
    public VacancyApplication apply(User candidate, String coverLetter, List<Project> projects) {
        Objects.requireNonNull(candidate, "кандидат");
        Instant now = now();
        if (getState() != VacancyState.OPEN || !validUntil.isAfter(now) || !isApproved()) {
            throw new ApplicationRejectedException(ApplyRejection.VACANCY_NOT_OPEN);
        }
        if (company.isTeamMember(candidate)) {
            throw new ApplicationRejectedException(ApplyRejection.OWN_COMPANY);
        }
        if (applications.stream().anyMatch(a -> a.getCandidate() == candidate)) {
            throw new ApplicationRejectedException(ApplyRejection.ALREADY_APPLIED);
        }
        if (projects == null || projects.isEmpty() || projects.size() > MAX_PROJECTS
                || projects.stream().distinct().count() != projects.size()
                || projects.stream().anyMatch(p -> p.getAuthor() != candidate)) {
            throw new ApplicationRejectedException(ApplyRejection.INVALID_PROJECTS);
        }
        VacancyApplication a = new VacancyApplication(this, candidate, coverLetter, projects, now);
        applications.add(a);
        company.notifier().notify(author.getId(), NotificationType.APPLICATION_RECEIVED, id);
        return a;
    }

    // ---------- інші методи діаграми класів ----------

    /**
     * перевіритиНаШахрайство(): кандидата вимагають заплатити наперед (навчання, реєстрація, депозит…)
     * або перейти в месенджер. Рахується лише вимога: згадка месенджера, передоплата фрилансеру
     * чи збіг одразу після заперечення («ніколи не просимо оплатити…») — не шахрайство.
     */
    public boolean checkForFraud() {
        String text = (title + " " + description).replaceAll("<[^>]+>", " ").toLowerCase(Locale.ROOT);
        for (Pattern p : SCAM_PATTERNS) {
            Matcher m = p.matcher(text);
            while (m.find()) {
                String before = text.substring(Math.max(0, m.start() - 40), m.start());
                if (!NEGATION_BEFORE.matcher(before).find()) return true;
            }
        }
        return false;
    }

    /** Вакансія "0..*" o-- "0..15" Навичка : вимоги. */
    public void addSkill(Skill skill) {
        if (skills.contains(skill)) throw new IllegalArgumentException("Навичку вже додано");
        if (skills.size() >= MAX_SKILLS) throw new IllegalStateException("Не більше " + MAX_SKILLS + " навичок");
        skills.add(skill);
    }

    /** ЗбереженийПошук "0..*" -- "0..*" Вакансія : надсилає — чи відповідає відкрита вакансія фільтрам пошуку. */
    public boolean matches(SavedSearch search) {
        if (getState() != VacancyState.OPEN || !isApproved()) return false;
        var f = search.getFilters();
        if (f.containsKey("kind") && !kind.name().equalsIgnoreCase(f.get("kind"))) return false;
        if (f.containsKey("skill") && !skills.contains(new Skill(f.get("skill")))) return false;
        return !f.containsKey("q") || title.toLowerCase(Locale.ROOT).contains(f.get("q").toLowerCase(Locale.ROOT));
    }

    public void setTitle(String title) {
        if (title == null || title.isBlank()) throw new IllegalArgumentException("Назва вакансії обов'язкова");
        requireEditable();
        this.title = title.trim();
        rescreenAfterEdit();
    }

    public void setDescription(String description) {
        requireEditable();
        this.description = Objects.requireNonNullElse(description, "");
        rescreenAfterEdit();
    }

    /** оплатаВід, оплатаДо [0..1]: невід'ємні, від ≤ до. */
    public void setPay(Integer from, Integer to) {
        requireEditable();
        if ((from != null && from < 0) || (to != null && to < 0)) throw new IllegalArgumentException("Оплата не може бути від'ємною");
        if (from != null && to != null && from > to) throw new IllegalArgumentException("оплатаВід > оплатаДо");
        this.payFrom = from;
        this.payTo = to;
    }

    /** Редагують лише вакансію в стані «Активна»: у кошику зберігається копія, стерту не змінюють. */
    private void requireEditable() {
        VacancyState s = getState();
        if (s == VacancyState.TRASH || s == VacancyState.ERASED) {
            throw new IllegalStateException("Вакансію в стані " + s + " не редагують");
        }
    }

    /** Розміщену вакансію зі зміненим текстом із ознаками шахрайства знову бачить модератор. */
    private void rescreenAfterEdit() {
        if (status != VacancyStatus.DRAFT && checkForFraud()) {
            moderationStatus = ModerationStatus.UNDER_REVIEW;
        }
    }

    // ---------- Модерований ----------

    @Override public String ownerId() { return author.getId(); }
    @Override public String objectType() { return "vacancy"; }

    @Override
    public void applyDecision(ModerationStatus decision, String note) { moderationStatus = Objects.requireNonNull(decision); }

    @Override public ModerationStatus getModerationStatus() { return moderationStatus; }

    /** схвалені (Z): вакансія видима кандидатам лише після схвалення. */
    public boolean isApproved() { return moderationStatus == ModerationStatus.APPROVED; }

    // ---------- допоміжне ----------

    private VacancyState require(VacancyEvent event, VacancyState... allowed) {
        VacancyState s = getState();
        Set<VacancyState> ok = EnumSet.noneOf(VacancyState.class);
        Collections.addAll(ok, allowed);
        if (!ok.contains(s)) {
            throw new TransitionRejectedException(s, event, "недопустимо в поточному стані");
        }
        return s;
    }

    private void requireTeamMember(User actor) {
        if (actor == null || !company.isTeamMember(actor)) {
            throw new IllegalArgumentException("Дію виконує лише член команди компанії");
        }
    }

    /**
     * простийТекст(опис): опис зберігається HTML-розміткою редактора, тому знімаються лише теги
     * (кожен тег — пробіл), пробіли згортаються; довжина — у символах Unicode.
     */
    static int plainTextLength(String html) {
        String plain = html.replaceAll("<[^>]+>", " ")
                .replaceAll("\\s+", " ")
                .trim();
        return plain.codePointCount(0, plain.length());
    }

    Instant now() { return company.now(); }

    // ---------- запити ----------

    public String getId() { return id; }
    public Company getCompany() { return company; }
    public User getAuthor() { return author; }
    public String getTitle() { return title; }
    public VacancyKind getKind() { return kind; }
    public Integer getPayFrom() { return payFrom; }
    public Integer getPayTo() { return payTo; }
    public String getDescription() { return description; }
    public VacancyStatus getStatus() { return status; }
    public Instant getValidUntil() { return validUntil; }
    public Instant getClosedAt() { return closedAt; }
    public Instant getDeletedAt() { return deletedAt; }
    public List<VacancyApplication> getApplications() { return Collections.unmodifiableList(applications); }
    public List<Skill> getSkills() { return Collections.unmodifiableList(skills); }
}
