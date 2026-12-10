package ua.ztu.mapz.searchtalent.app;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import ua.ztu.mapz.searchtalent.content.Project;
import ua.ztu.mapz.searchtalent.hiring.ApplicationRejectedException;
import ua.ztu.mapz.searchtalent.hiring.ApplicationStatus;
import ua.ztu.mapz.searchtalent.hiring.ApplyRejection;
import ua.ztu.mapz.searchtalent.hiring.Company;
import ua.ztu.mapz.searchtalent.hiring.CompanyMember;
import ua.ztu.mapz.searchtalent.hiring.CompanyRole;
import ua.ztu.mapz.searchtalent.hiring.TransitionRejectedException;
import ua.ztu.mapz.searchtalent.hiring.Vacancy;
import ua.ztu.mapz.searchtalent.hiring.VacancyApplication;
import ua.ztu.mapz.searchtalent.hiring.VacancyEvent;
import ua.ztu.mapz.searchtalent.hiring.VacancyKind;
import ua.ztu.mapz.searchtalent.hiring.VacancyState;
import ua.ztu.mapz.searchtalent.moderation.ModerationStatus;
import ua.ztu.mapz.searchtalent.notifications.NotificationType;
import ua.ztu.mapz.searchtalent.profiles.SavedSearch;
import ua.ztu.mapz.searchtalent.profiles.Skill;
import ua.ztu.mapz.searchtalent.content.InvitationStatus;
import ua.ztu.mapz.searchtalent.profiles.User;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * JSON API вебінтерфейсу модуля «Найм» (AGENTS.md, «Вебінтерфейс»). Кожен маршрут відповідає дії
 * варіанта використання UC32–UC36, UC41/UC42 і лише викликає методи доменних класів; відмови домену
 * перетворюються на коди HTTP: 409 — відмова переходу чи передумови, 403 — немає прав, 400 — невірні дані.
 */
final class WebApi {
    /** Підказки для кнопок: таблиця «стан × подія» (Лаб. 10). Сервер однаково перевіряє кожну подію. */
    private static final Map<VacancyState, List<VacancyEvent>> BUTTONS = Map.of(
            VacancyState.DRAFT, List.of(VacancyEvent.PUBLISH, VacancyEvent.DELETE),
            VacancyState.OPEN, List.of(VacancyEvent.EXTEND, VacancyEvent.CLOSE, VacancyEvent.DELETE),
            VacancyState.CLOSED, List.of(VacancyEvent.EXTEND, VacancyEvent.DELETE),
            VacancyState.EXPIRED, List.of(VacancyEvent.EXTEND, VacancyEvent.DELETE),
            VacancyState.TRASH, List.of(VacancyEvent.RESTORE, VacancyEvent.ERASE),
            VacancyState.ERASED, List.of());

    private final HiringStore store;

    WebApi(HiringStore store) { this.store = store; }

    void register(HttpServer server) {
        server.createContext("/api/", this::handleApi);
        server.createContext("/", this::handleStatic);
    }

    // ---------- обробка запиту ----------

    /** Помилка з кодом HTTP. */
    static final class ApiException extends RuntimeException {
        final int status;

        ApiException(int status, String message) {
            super(message);
            this.status = status;
        }
    }

    /** Розібраний запит: метод, сегменти шляху після /api/, параметри рядка запиту й тіла форми, поточний користувач. */
    private final class Request {
        final String method;
        final String[] parts;
        final Map<String, String> params = new LinkedHashMap<>();
        final String userId;
        int status = 200;

        Request(HttpExchange ex) throws IOException {
            method = ex.getRequestMethod();
            String path = ex.getRequestURI().getRawPath().substring("/api/".length());
            parts = Arrays.stream(path.split("/")).filter(s -> !s.isEmpty()).map(WebApi::decode).toArray(String[]::new);
            parseForm(ex.getRequestURI().getRawQuery(), params);
            try (InputStream in = ex.getRequestBody()) {
                parseForm(new String(in.readAllBytes(), StandardCharsets.UTF_8), params);
            }
            userId = ex.getRequestHeaders().getFirst("X-User");
        }

        /** Сегменти шляху за шаблоном ("vacancies/*&#47;events/*"); null, якщо не збігається. */
        List<String> match(String m, String pattern) {
            if (!method.equals(m)) return null;
            String[] p = pattern.split("/");
            if (p.length != parts.length) return null;
            List<String> args = new ArrayList<>();
            for (int i = 0; i < p.length; i++) {
                if (p[i].equals("*")) args.add(parts[i]);
                else if (!p[i].equals(parts[i])) return null;
            }
            return args;
        }

        String param(String name) {
            String v = params.get(name);
            return v == null || v.isBlank() ? null : v.trim();
        }

        String required(String name, String label) {
            String v = param(name);
            if (v == null) throw new ApiException(400, "Поле «" + label + "» обов'язкове");
            return v;
        }

        Integer intParam(String name) {
            String v = param(name);
            if (v == null) return null;
            try {
                return Integer.valueOf(v);
            } catch (NumberFormatException e) {
                throw new ApiException(400, "Очікується ціле число: " + name);
            }
        }

        /** Поточний користувач (модуль «Акаунти» в Лаб. 11 не генерувався — демо-вибір, заголовок X-User). */
        User me() {
            return store.user(userId).orElseThrow(() -> new ApiException(401, "Оберіть користувача"));
        }
    }

    private void handleApi(HttpExchange ex) throws IOException {
        int status;
        Object body;
        try {
            Request rq = new Request(ex);
            synchronized (store) {
                body = route(rq);
            }
            status = rq.status;
        } catch (ApiException e) {
            status = e.status;
            body = error(e.getMessage(), null);
        } catch (TransitionRejectedException e) {
            status = 409;
            body = error(transitionMessage(e), "TRANSITION_REJECTED");
        } catch (ApplicationRejectedException e) {
            status = 409;
            body = error(rejectionMessage(e.getReason()), e.getReason().name());
        } catch (IllegalStateException e) {
            status = 409;
            body = error(e.getMessage(), null);
        } catch (IllegalArgumentException e) {
            status = 400;
            body = error(e.getMessage(), null);
        }
        send(ex, status, "application/json; charset=utf-8", Json.write(body).getBytes(StandardCharsets.UTF_8));
    }

    private Object route(Request r) {
        List<String> a;
        // --- сесія, сповіщення, система ---
        if (r.match("GET", "session") != null) return session();
        if (r.match("GET", "me") != null) return me(r.me());
        if (r.match("GET", "notifications") != null) return store.inbox().of(r.me().getId());
        if (r.match("POST", "notifications/read") != null) {
            store.inbox().markAllRead(r.me().getId());
            return Json.obj("ok", true);
        }
        if (r.match("POST", "system/daily") != null) {
            r.me();
            return Json.obj("expired", store.runDailyMaintenance());
        }
        if (r.match("POST", "system/advance") != null) {
            r.me();
            Integer days = r.intParam("days");
            store.clock().advanceDays(days == null ? 1 : days);
            return session();
        }
        // --- UC35: пошук і відгук ---
        if (r.match("GET", "vacancies") != null) return searchVacancies(r);
        if ((a = r.match("GET", "vacancies/*")) != null) return vacancyDetail(vacancy(a.get(0)), r);
        if ((a = r.match("POST", "vacancies/*/apply")) != null) return apply(vacancy(a.get(0)), r);
        if ((a = r.match("POST", "vacancies/*/withdraw")) != null) return withdraw(vacancy(a.get(0)), r.me());
        if (r.match("GET", "my/applications") != null) return myApplications(r.me());
        // --- UC34: вакансія й переходи діаграми станів ---
        if ((a = r.match("POST", "vacancies/*/events/*")) != null) return fire(vacancy(a.get(0)), a.get(1), r);
        if ((a = r.match("POST", "vacancies/*/edit")) != null) return edit(vacancy(a.get(0)), r);
        // --- UC36: розгляд відгуків ---
        if ((a = r.match("POST", "vacancies/*/applications/*/status")) != null) {
            return changeStatus(vacancy(a.get(0)), a.get(1), r);
        }
        // --- UC32, UC33: компанії ---
        if (r.match("GET", "companies") != null) return store.companies().stream().map(this::companyBrief).toList();
        if (r.match("POST", "companies") != null) return createCompany(r);
        if ((a = r.match("GET", "companies/*")) != null) return companyDetail(company(a.get(0)), r);
        if ((a = r.match("POST", "companies/*/vacancies")) != null) return createVacancy(company(a.get(0)), r);
        if ((a = r.match("POST", "companies/*/members")) != null) return inviteMember(company(a.get(0)), r);
        if ((a = r.match("POST", "companies/*/members/respond")) != null) return respondInvite(company(a.get(0)), r);
        if ((a = r.match("POST", "companies/*/verification/request")) != null) return requestCode(company(a.get(0)), r);
        if ((a = r.match("POST", "companies/*/verification/confirm")) != null) return confirmCode(company(a.get(0)), r);
        // --- UC34 А1: модерація вакансій адміністратором платформи ---
        if (r.match("GET", "moderation") != null) return moderationQueue(r);
        if ((a = r.match("POST", "moderation/*")) != null) return moderate(vacancy(a.get(0)), r);
        throw new ApiException(404, "Невідомий запит: " + r.method + " /api/" + String.join("/", r.parts));
    }

    // ---------- сесія ----------

    private Object session() {
        return Json.obj(
                "users", store.users().stream().map(this::userJson).toList(),
                "now", store.clock().instant(),
                "offsetDays", store.clock().offsetDays());
    }

    private Object me(User me) {
        List<Object> companies = new ArrayList<>();
        for (Company c : store.companies()) {
            membership(c, me).ifPresent(m -> companies.add(Json.obj(
                    "company", companyBrief(c), "role", m.getRole(), "status", m.getStatus())));
        }
        return Json.obj("user", userJson(me), "unread", store.inbox().unread(me.getId()), "companies", companies,
                "projects", store.projectsOf(me).stream().map(this::projectJson).toList());
    }

    // ---------- вакансії ----------

    /** Пошук відкритих схвалених вакансій за фільтрами — {@code Vacancy.matches(ЗбереженийПошук)}. */
    private Object searchVacancies(Request r) {
        Map<String, String> filters = new LinkedHashMap<>();
        for (String key : List.of("q", "kind", "skill")) {
            if (r.param(key) != null) filters.put(key, r.param(key));
        }
        User viewer = store.user(r.userId).orElse(store.users().get(0));
        SavedSearch search = new SavedSearch(viewer, "пошук", "vacancies", filters, false);
        return store.vacancies().stream().filter(v -> v.matches(search)).map(this::vacancyCard).toList();
    }

    private Object vacancyDetail(Vacancy v, Request r) {
        User me = store.user(r.userId).orElse(null);
        boolean member = me != null && v.getCompany().isTeamMember(me);
        boolean admin = me != null && store.isAdmin(me);
        boolean visible = v.getState() == VacancyState.OPEN && v.isApproved();
        if (!visible && !member && !admin) throw new ApiException(404, "Вакансію не знайдено або вона не опублікована");

        Map<String, Object> d = vacancyCard(v);
        d.put("description", v.getDescription());
        d.put("author", userJson(v.getAuthor()));
        d.put("isMember", member);
        d.put("isAdmin", admin);
        if (member || admin) {
            d.put("history", store.history(v.getId()));
            d.put("closedAt", v.getClosedAt());
            d.put("deletedAt", v.getDeletedAt());
            d.put("trashCopy", store.hasTrashCopy(v.getId()));
            d.put("buttons", BUTTONS.get(v.getState()));
            d.put("fraudSuspected", v.checkForFraud());
        }
        if (member) {
            d.put("applications", v.getApplications().stream().map(this::applicationJson).toList());
        }
        if (me != null && !member) {
            Optional<VacancyApplication> mine = myApplication(v, me);
            d.put("myApplication", mine.map(this::applicationJson).orElse(null));
            d.put("myProjects", store.projectsOf(me).stream().map(this::projectJson).toList());
        }
        return d;
    }

    /** UC35: Вакансія.відгукнутися — передумови й відмови Z «ВідгукнутисяПовна» перевіряє домен. */
    private Object apply(Vacancy v, Request r) {
        User me = r.me();
        List<Project> projects = new ArrayList<>();
        String ids = r.param("projects");
        if (ids != null) {
            for (String id : ids.split(",")) {
                projects.add(store.project(id.trim()).orElseThrow(() -> new ApiException(400, "Немає проєкту " + id)));
            }
        }
        v.apply(me, r.param("coverLetter"), projects);
        r.status = 201;
        return vacancyDetail(v, r);
    }

    /** Відкликати відгук (Z «ВідкликатиВідгук»). */
    private Object withdraw(Vacancy v, User me) {
        VacancyApplication app = myApplication(v, me).orElseThrow(() -> new ApiException(404, "Відгуку не знайдено"));
        app.withdraw();
        return applicationJson(app);
    }

    private Object myApplications(User me) {
        List<Object> list = new ArrayList<>();
        for (Vacancy v : store.vacancies()) {
            myApplication(v, me).ifPresent(app -> {
                Map<String, Object> j = applicationJson(app);
                j.put("vacancy", vacancyCard(v));
                list.add(j);
            });
        }
        return list;
    }

    /** UC34: подія діаграми станів. Виконавець — член команди; T9 — також адміністратор платформи. */
    private Object fire(Vacancy v, String eventName, Request r) {
        User me = r.me();
        VacancyEvent event;
        try {
            event = VacancyEvent.valueOf(eventName);
        } catch (IllegalArgumentException e) {
            throw new ApiException(400, "Невідома подія: " + eventName);
        }
        if (event == VacancyEvent.CLOSE_EXPIRED) {
            throw new ApiException(403, "T4 виконує лише планувальник (UC41 → UC42)");
        }
        boolean allowed = v.getCompany().isTeamMember(me) || (event == VacancyEvent.ERASE && store.isAdmin(me));
        if (!allowed) throw new ApiException(403, "Дію виконує лише член команди компанії");
        boolean erase = event == VacancyEvent.ERASE;
        store.fire(v, event, me);
        if (erase) return Json.obj("id", v.getId(), "state", v.getState(), "erased", true);
        return vacancyDetail(v, r);
    }

    /** UC34, крок 1: заповнити назву, опис, оплату, навички (редагування — лише в стані «Активна», перевіряє домен). */
    private Object edit(Vacancy v, Request r) {
        User me = r.me();
        requireMember(v.getCompany(), me);
        if (r.params.containsKey("title")) v.setTitle(r.param("title"));
        if (r.params.containsKey("description")) v.setDescription(r.params.get("description"));
        if (r.params.containsKey("payFrom") || r.params.containsKey("payTo")) v.setPay(r.intParam("payFrom"), r.intParam("payTo"));
        addSkills(v, r.param("skills"));
        return vacancyDetail(v, r);
    }

    // ---------- UC36 ----------

    private Object changeStatus(Vacancy v, String candidateId, Request r) {
        requireMember(v.getCompany(), r.me());
        VacancyApplication app = v.getApplications().stream()
                .filter(x -> x.getCandidate().getId().equals(candidateId)).findFirst()
                .orElseThrow(() -> new ApiException(404, "Відгуку не знайдено"));
        ApplicationStatus status;
        try {
            status = ApplicationStatus.valueOf(r.required("status", "статус"));
        } catch (IllegalArgumentException e) {
            throw new ApiException(400, "Невідомий статус відгуку");
        }
        app.changeStatus(status);
        return applicationJson(app);
    }

    // ---------- UC32, UC33 ----------

    private Object createCompany(Request r) {
        Company c = store.createCompany(r.me(), r.required("slug", "slug"), r.required("name", "назва"),
                r.required("type", "тип"));
        r.status = 201;
        return companyBrief(c);
    }

    private Object companyDetail(Company c, Request r) {
        User me = store.user(r.userId).orElse(null);
        Optional<CompanyMember> m = me == null ? Optional.empty() : membership(c, me);
        boolean member = me != null && c.isTeamMember(me);
        Map<String, Object> d = companyBrief(c);
        d.put("verifiedAt", c.getVerifiedAt());
        d.put("myRole", m.map(CompanyMember::getRole).orElse(null));
        d.put("myStatus", m.map(CompanyMember::getStatus).orElse(null));
        d.put("canEdit", m.map(CompanyMember::canEditCompany).orElse(false));
        d.put("isMember", member);
        d.put("team", c.team().stream().map(x -> Json.obj("user", userJson(x.getUser()), "role", x.getRole(),
                "status", x.getStatus())).toList());
        d.put("vacancies", c.getVacancies().stream()
                .filter(v -> member || (v.getState() == VacancyState.OPEN && v.isApproved()))
                .map(this::vacancyCard).toList());
        if (member) {
            d.put("candidates", store.users().stream()
                    .filter(u -> c.team().stream().noneMatch(x -> x.getUser() == u))
                    .map(this::userJson).toList());
        }
        return d;
    }

    /** UC34, T1: вакансію-чернетку створює компанія (композиція). */
    private Object createVacancy(Company c, Request r) {
        User me = r.me();
        requireMember(c, me);
        VacancyKind kind;
        try {
            kind = VacancyKind.valueOf(r.required("kind", "вид"));
        } catch (IllegalArgumentException e) {
            throw new ApiException(400, "Невідомий вид вакансії");
        }
        Vacancy v = c.createVacancy(me, r.required("title", "назва"), kind);
        if (r.param("description") != null) v.setDescription(r.params.get("description"));
        v.setPay(r.intParam("payFrom"), r.intParam("payTo"));
        addSkills(v, r.param("skills"));
        store.recordCreated(v);
        r.status = 201;
        return vacancyDetail(v, r);
    }

    /** UC32: запроситиУчасника(к, роль); запрошений отримує сповіщення company_invite. */
    private Object inviteMember(Company c, Request r) {
        User me = r.me();
        if (!membership(c, me).map(CompanyMember::canEditCompany).orElse(false)) {
            throw new ApiException(403, "Запрошувати може лише власник або адміністратор компанії");
        }
        User invitee = store.user(r.required("userId", "користувач")).orElseThrow(() -> new ApiException(400, "Немає користувача"));
        CompanyRole role;
        try {
            role = CompanyRole.valueOf(r.required("role", "роль"));
        } catch (IllegalArgumentException e) {
            throw new ApiException(400, "Невідома роль");
        }
        if (role == CompanyRole.OWNER) throw new ApiException(400, "Власник у компанії один — її творець");
        c.inviteMember(invitee, role);
        store.inbox().notify(invitee.getId(), NotificationType.COMPANY_INVITE, c.getSlug());
        r.status = 201;
        return companyDetail(c, r);
    }

    /** UC32: прийняти() / відхилити() запрошення до команди. */
    private Object respondInvite(Company c, Request r) {
        User me = r.me();
        CompanyMember m = c.getMembers().stream()
                .filter(x -> x.getUser() == me && x.getStatus() == InvitationStatus.PENDING).findFirst()
                .orElseThrow(() -> new ApiException(404, "Запрошення не знайдено"));
        boolean accept = "accept".equals(r.required("answer", "відповідь"));
        if (accept) m.accept();
        else m.decline();
        store.inbox().notify(c.ownerId(), accept ? NotificationType.COMPANY_INVITE_ACCEPTED
                : NotificationType.COMPANY_INVITE_DECLINED, c.getSlug());
        return companyDetail(c, r);
    }

    /** UC33, кроки 1–6: код надсилається листом (у демо — у скриньку застосунку замість Resend). */
    private Object requestCode(Company c, Request r) {
        User me = r.me();
        requireEditor(c, me);
        if (c.isVerified()) throw new ApiException(409, "Компанію вже верифіковано");
        String code = c.requestDomainVerification();
        store.inbox().mail(me.getId(), "Код верифікації компанії «" + c.getName() + "»",
                "Ваш код: " + code + ". Введіть його на сторінці верифікації компанії.");
        return Json.obj("sent", true);
    }

    /** UC33, кроки 7–12: верифікуватиЗаДоменом(код); власників і адміністраторів компанії сповіщено. */
    private Object confirmCode(Company c, Request r) {
        requireEditor(c, r.me());
        if (!c.verifyByDomain(r.required("code", "код"))) throw new ApiException(409, "Невірний код");
        for (CompanyMember m : c.team()) {
            if (m.canEditCompany()) store.inbox().notify(m.getUser().getId(), NotificationType.COMPANY_VERIFIED, c.getSlug());
        }
        return companyDetail(c, r);
    }

    // ---------- модерація ----------

    private Object moderationQueue(Request r) {
        requireAdmin(r.me());
        return store.vacancies().stream()
                .filter(v -> v.getModerationStatus() == ModerationStatus.UNDER_REVIEW)
                .map(v -> {
                    Map<String, Object> j = vacancyCard(v);
                    j.put("description", v.getDescription());
                    j.put("fraudSuspected", v.checkForFraud());
                    return j;
                }).toList();
    }

    /** Рішення модератора (інтерфейс «Модерований»): схвалити або прибрати вакансію. */
    private Object moderate(Vacancy v, Request r) {
        requireAdmin(r.me());
        ModerationStatus decision;
        try {
            decision = ModerationStatus.valueOf(r.required("decision", "рішення"));
        } catch (IllegalArgumentException e) {
            throw new ApiException(400, "Невідоме рішення");
        }
        if (decision == ModerationStatus.UNDER_REVIEW) throw new ApiException(400, "Оберіть рішення");
        v.applyDecision(decision, r.param("note"));
        store.inbox().notify(v.ownerId(), decision == ModerationStatus.APPROVED
                ? NotificationType.VACANCY_APPROVED : NotificationType.MODERATION_DECISION, v.getId());
        return vacancyCard(v);
    }

    // ---------- допоміжне ----------

    private Vacancy vacancy(String id) {
        return store.vacancy(id).orElseThrow(() -> new ApiException(404, "Вакансію не знайдено"));
    }

    private Company company(String slug) {
        return store.company(slug).orElseThrow(() -> new ApiException(404, "Компанію не знайдено"));
    }

    private void requireMember(Company c, User u) {
        if (!c.isTeamMember(u)) throw new ApiException(403, "Дію виконує лише член команди компанії");
    }

    private void requireEditor(Company c, User u) {
        if (!membership(c, u).map(CompanyMember::canEditCompany).orElse(false)) {
            throw new ApiException(403, "Верифікує компанію лише її власник або адміністратор");
        }
    }

    private void requireAdmin(User u) {
        if (!store.isAdmin(u)) throw new ApiException(403, "Доступно лише адміністратору платформи");
    }

    private static Optional<CompanyMember> membership(Company c, User u) {
        return c.getMembers().stream()
                .filter(m -> m.getUser() == u && m.getStatus() != InvitationStatus.DECLINED).findFirst();
    }

    private static Optional<VacancyApplication> myApplication(Vacancy v, User me) {
        return v.getApplications().stream().filter(a -> a.getCandidate() == me).findFirst();
    }

    private static void addSkills(Vacancy v, String csv) {
        if (csv == null) return;
        for (String s : csv.split(",")) {
            if (s.isBlank()) continue;
            Skill skill = new Skill(s);
            if (!v.getSkills().contains(skill)) v.addSkill(skill);
        }
    }

    private Map<String, Object> userJson(User u) {
        return Json.obj("id", u.getId(), "name", u.getName(), "admin", store.isAdmin(u));
    }

    private Map<String, Object> projectJson(Project p) {
        return Json.obj("id", p.getId(), "title", p.getTitle(), "description", p.getDescription());
    }

    private Map<String, Object> companyBrief(Company c) {
        return Json.obj("slug", c.getSlug(), "name", c.getName(), "type", c.getType(), "verified", c.isVerified(),
                "openVacancies", c.getVacancies().stream()
                        .filter(v -> v.getState() == VacancyState.OPEN && v.isApproved()).count());
    }

    private Map<String, Object> vacancyCard(Vacancy v) {
        return Json.obj("id", v.getId(), "title", v.getTitle(), "kind", v.getKind(),
                "payFrom", v.getPayFrom(), "payTo", v.getPayTo(),
                "skills", v.getSkills().stream().map(Skill::getName).toList(),
                "company", Json.obj("slug", v.getCompany().getSlug(), "name", v.getCompany().getName(),
                        "verified", v.getCompany().isVerified()),
                "state", v.getState(), "moderation", v.getModerationStatus(), "validUntil", v.getValidUntil(),
                "applicationsCount", v.getApplications().stream()
                        .filter(a -> a.getStatus() != ApplicationStatus.WITHDRAWN).count());
    }

    private Map<String, Object> applicationJson(VacancyApplication a) {
        return Json.obj("vacancyId", a.getVacancy().getId(), "candidate", userJson(a.getCandidate()),
                "coverLetter", a.getCoverLetter(), "submittedAt", a.getSubmittedAt(), "status", a.getStatus(),
                "viewedAt", a.getViewedAt(), "withdrawnAt", a.getWithdrawnAt(),
                "projects", a.getProjects().stream().map(this::projectJson).toList());
    }

    private static Map<String, Object> error(String message, String code) {
        return Json.obj("error", message, "code", code);
    }

    private static String transitionMessage(TransitionRejectedException e) {
        return switch (e.getReason()) {
            case "опис закороткий" -> "Вакансія не готова до публікації: опис коротший за "
                    + Vacancy.MIN_DESCRIPTION_LENGTH + " символів (охоронна умова T2)";
            case "потрібна оплата" -> "Вакансія не готова до публікації: для роботи й стажування вкажіть оплату (охоронна умова T2)";
            case "у кошику менше 60 днів" -> "Стерти можна лише через 60 днів у кошику або адміністратору платформи (умова T9)";
            case "термін дії не минув" -> "Термін дії вакансії ще не минув (умова T4)";
            default -> "Недопустимо в поточному стані: подія " + e.getEvent() + " у стані " + e.getState();
        };
    }

    private static String rejectionMessage(ApplyRejection reason) {
        return switch (reason) {
            case VACANCY_NOT_OPEN -> "Вакансія не відкрита для відгуків";
            case OWN_COMPANY -> "Не можна відгукнутися на вакансію власної компанії";
            case ALREADY_APPLIED -> "Ви вже відгукнулися на цю вакансію";
            case INVALID_PROJECTS -> "Оберіть від 1 до " + Vacancy.MAX_PROJECTS + " власних проєктів";
        };
    }

    // ---------- статичні файли інтерфейсу ----------

    private static final Map<String, String> TYPES = Map.of(
            "html", "text/html; charset=utf-8", "js", "text/javascript; charset=utf-8",
            "css", "text/css; charset=utf-8", "svg", "image/svg+xml");

    private void handleStatic(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        String name = path.equals("/") ? "index.html" : path.substring(1);
        if (!name.matches("[a-z0-9_-]+\\.(html|js|css|svg)")) {
            send(ex, 404, "text/plain; charset=utf-8", "Не знайдено".getBytes(StandardCharsets.UTF_8));
            return;
        }
        try (InputStream in = WebApi.class.getResourceAsStream("/web/" + name)) {
            if (in == null) {
                send(ex, 404, "text/plain; charset=utf-8", "Не знайдено".getBytes(StandardCharsets.UTF_8));
                return;
            }
            send(ex, 200, TYPES.get(name.substring(name.lastIndexOf('.') + 1)), in.readAllBytes());
        }
    }

    // ---------- HTTP ----------

    static void send(HttpExchange ex, int code, String type, byte[] bytes) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(code, bytes.length == 0 ? -1 : bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static void parseForm(String raw, Map<String, String> into) {
        if (raw == null || raw.isEmpty()) return;
        for (String pair : raw.split("&")) {
            if (pair.isEmpty()) continue;
            int i = pair.indexOf('=');
            String key = decode(i < 0 ? pair : pair.substring(0, i));
            into.put(key, i < 0 ? "" : decode(pair.substring(i + 1)));
        }
    }

    private static String decode(String s) { return URLDecoder.decode(s, StandardCharsets.UTF_8); }
}
