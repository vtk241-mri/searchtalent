package ua.ztu.mapz.searchtalent.hiring;

import ua.ztu.mapz.searchtalent.content.InvitationStatus;
import ua.ztu.mapz.searchtalent.content.Project;
import ua.ztu.mapz.searchtalent.moderation.ModerationStatus;
import ua.ztu.mapz.searchtalent.moderation.Moderated;
import ua.ztu.mapz.searchtalent.notifications.Notifier;
import ua.ztu.mapz.searchtalent.profiles.User;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Клас «Компанія» (Лаб. 2, рис. 4) з інваріантами статичної Alloy-моделі (Лаб. 8):
 * команда 1..25, у команді є власник, користувач входить до команди не більше одного разу.
 */
public class Company implements Moderated {
    /** Компанія "1" *-- "1..25" ЧленКомпанії. */
    public static final int MAX_TEAM = 25;

    private final String slug;
    private final String name;
    private final String type;
    private Instant verifiedAt;
    private String verificationMethod;
    private String pendingVerificationCode;
    private ModerationStatus moderationStatus = ModerationStatus.APPROVED;
    private final Clock clock;
    private final List<CompanyMember> members = new ArrayList<>();
    private final List<Vacancy> vacancies = new ArrayList<>();
    private final List<Project> portfolio = new ArrayList<>();
    private TrashCopyStore trashStore = TrashCopyStore.NONE;
    private Notifier notifier = Notifier.NONE;
    private int vacancySeq;

    /** Компанію створює її власник: команда одразу містить члена з роллю OWNER (факт УКомпаніїЄВласник). */
    public Company(String slug, String name, String type, User owner, Clock clock) {
        this.slug = requireText(slug, "slug");
        this.name = requireText(name, "назва");
        this.type = requireText(type, "тип");
        this.clock = Objects.requireNonNull(clock, "годинник");
        members.add(new CompanyMember(this, Objects.requireNonNull(owner, "власник"), CompanyRole.OWNER, InvitationStatus.ACCEPTED));
    }

    /** запроситиУчасника(к, роль): ЧленКомпанії зі статусом pending. */
    public CompanyMember inviteMember(User user, CompanyRole role) {
        if (team().stream().anyMatch(m -> m.getUser() == user)) {
            throw new IllegalArgumentException("Користувач уже в команді компанії");   // ОдинЧленствоВКомпанії
        }
        if (team().size() >= MAX_TEAM) {
            throw new IllegalStateException("У команді не більше " + MAX_TEAM + " учасників");
        }
        CompanyMember m = new CompanyMember(this, user, role, InvitationStatus.PENDING);
        members.add(m);
        return m;
    }

    /** Крок перед верифікацією: шестизначний код надсилається на пошту домену компанії. */
    public String requestDomainVerification() {
        pendingVerificationCode = String.format("%06d", new SecureRandom().nextInt(1_000_000));
        return pendingVerificationCode;
    }

    /** верифікуватиЗаДоменом(код): boolean. */
    public boolean verifyByDomain(String code) {
        if (pendingVerificationCode == null || !pendingVerificationCode.equals(code)) return false;
        verifiedAt = now();
        verificationMethod = "email_domain";
        pendingVerificationCode = null;
        return true;
    }

    /**
     * T1 (створення вакансії) — у моделі «опублікуватиВакансію(в)»; частину композиції створює ціле.
     * Передумова (Z, ОпублікуватиВакансію): автор — член команди компанії.
     */
    public Vacancy createVacancy(User author, String title, VacancyKind kind) {
        if (!isTeamMember(author)) throw new IllegalArgumentException("Вакансію створює лише член команди компанії");
        Vacancy v = new Vacancy(this, slug + "-v" + (++vacancySeq), author, title, kind);
        vacancies.add(v);
        return v;
    }

    /** додатиПроєкт(п): Компанія "0..3" o-- "0..*" Проєкт. */
    public void addProject(Project project) {
        if (portfolio.contains(project)) throw new IllegalArgumentException("Проєкт уже в портфоліо компанії");
        project.linkCompany();
        portfolio.add(project);
    }

    /** Кінцевий стан T9: стерта вакансія зникає з композиції. */
    void removeVacancy(Vacancy v) { vacancies.remove(v); }

    /** Команда — учасники, що не відхилили запрошення (pending і accepted). */
    public List<CompanyMember> team() {
        return members.stream().filter(m -> m.getStatus() != InvitationStatus.DECLINED).toList();
    }

    /** (компанія в, к) ∈ команда (Z): прийнятий учасник команди. */
    public boolean isTeamMember(User user) {
        return members.stream().anyMatch(m -> m.getUser() == user && m.getStatus() == InvitationStatus.ACCEPTED);
    }

    public boolean isVerified() { return verifiedAt != null; }

    Instant now() { return clock.instant(); }

    public void setTrashCopyStore(TrashCopyStore store) { this.trashStore = Objects.requireNonNull(store); }
    public void setNotifier(Notifier notifier) { this.notifier = Objects.requireNonNull(notifier); }
    TrashCopyStore trashStore() { return trashStore; }
    Notifier notifier() { return notifier; }

    // ---------- Модерований ----------

    @Override
    public String ownerId() {
        return members.stream().filter(m -> m.getRole() == CompanyRole.OWNER).findFirst()
                .map(m -> m.getUser().getId()).orElseThrow();
    }

    @Override public String objectType() { return "company"; }

    @Override
    public void applyDecision(ModerationStatus decision, String note) { moderationStatus = Objects.requireNonNull(decision); }

    @Override public ModerationStatus getModerationStatus() { return moderationStatus; }

    // ---------- запити ----------

    public String getSlug() { return slug; }
    public String getName() { return name; }
    public String getType() { return type; }
    public Instant getVerifiedAt() { return verifiedAt; }
    public String getVerificationMethod() { return verificationMethod; }
    public List<CompanyMember> getMembers() { return Collections.unmodifiableList(members); }
    public List<Vacancy> getVacancies() { return Collections.unmodifiableList(vacancies); }
    public List<Project> getPortfolio() { return Collections.unmodifiableList(portfolio); }

    private static String requireText(String s, String what) {
        if (s == null || s.isBlank()) throw new IllegalArgumentException("Поле «" + what + "» обов'язкове");
        return s;
    }
}
