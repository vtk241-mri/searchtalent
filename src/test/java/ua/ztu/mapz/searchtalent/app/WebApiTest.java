package ua.ztu.mapz.searchtalent.app;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Вебінтерфейс модуля «Найм»: сценарії варіантів використання UC32–UC36, UC41/UC42 через JSON API
 * (models/Лаб1_специфікації_найм.md). Перевіряється, що API лише викликає домен: відмови домену
 * доходять до користувача з кодами 409/403/400, а стан не змінюється.
 * Демо-дані — {@link HiringStore#demo}: techno-sfera-v1…v3 відкриті, v4 — чернетка з коротким описом,
 * v5 — закрита; kod-lab-v1 — на модерації (компанія не верифікована).
 */
class WebApiTest {
    private HttpServer server;
    private final HttpClient http = HttpClient.newHttpClient();
    private String base;

    @BeforeEach
    void start() throws IOException {
        server = new SearchTalentApp(new InMemoryVacancyEventLog(), Clock.systemUTC()).start(0);
        base = "http://localhost:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() { server.stop(0); }

    private HttpResponse<String> call(String user, String method, String path, String... form) throws Exception {
        StringBuilder body = new StringBuilder();
        for (int i = 0; i < form.length; i += 2) {
            if (body.length() > 0) body.append('&');
            body.append(form[i]).append('=').append(URLEncoder.encode(form[i + 1], StandardCharsets.UTF_8));
        }
        var b = HttpRequest.newBuilder(URI.create(base + "/api/" + path))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .method(method, form.length == 0 ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body.toString()));
        if (user != null) b.header("X-User", user);
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static void assertStatus(int expected, HttpResponse<String> r) {
        assertEquals(expected, r.statusCode(), r.body());
    }

    @Test
    @DisplayName("ВІ-01 UC35: пошук за фільтрами повертає лише відкриті схвалені вакансії (Вакансія.відповідає)")
    void searchShowsOnlyOpenApproved() throws Exception {
        var all = call("u-maria", "GET", "vacancies");
        assertStatus(200, all);
        assertTrue(all.body().contains("techno-sfera-v1") && all.body().contains("techno-sfera-v3"));
        assertFalse(all.body().contains("techno-sfera-v4"), "чернетка не видима");
        assertFalse(all.body().contains("techno-sfera-v5"), "закрита не видима");
        assertFalse(all.body().contains("kod-lab-v1"), "на модерації не видима");

        var filtered = call("u-maria", "GET", "vacancies?kind=INTERNSHIP");
        assertTrue(filtered.body().contains("techno-sfera-v2") && !filtered.body().contains("techno-sfera-v1"));
        assertTrue(call("u-maria", "GET", "vacancies?skill=react").body().contains("techno-sfera-v3"));
        assertStatus(404, call("u-maria", "GET", "vacancies/techno-sfera-v4"));
    }

    @Test
    @DisplayName("ВІ-02 UC35: відгук з проєктами, відмови Z «ВідгукнутисяПовна» → 409, відкликання")
    void applyAndRejections() throws Exception {
        assertStatus(409, call("u-maria", "POST", "vacancies/techno-sfera-v2/apply", "coverLetter", "Без проєктів"));
        var ok = call("u-maria", "POST", "vacancies/techno-sfera-v2/apply", "coverLetter", "Хочу на стажування", "projects", "p1");
        assertStatus(201, ok);
        assertTrue(ok.body().contains("\"status\":\"NEW\""), ok.body());

        var again = call("u-maria", "POST", "vacancies/techno-sfera-v2/apply", "projects", "p2");
        assertStatus(409, again);
        assertTrue(again.body().contains("ALREADY_APPLIED"));
        assertTrue(call("u-ivan", "POST", "vacancies/techno-sfera-v2/apply", "projects", "p1").body().contains("INVALID_PROJECTS"),
                "чужий проєкт");
        assertTrue(call("u-olena", "POST", "vacancies/techno-sfera-v2/apply").body().contains("OWN_COMPANY"));
        assertTrue(call("u-ivan", "POST", "vacancies/techno-sfera-v2/apply", "projects", "p4,p4").body().contains("INVALID_PROJECTS"));

        assertTrue(call("u-andrii", "GET", "notifications").body().contains("APPLICATION_RECEIVED"), "автор вакансії сповіщений");
        var withdrawn = call("u-maria", "POST", "vacancies/techno-sfera-v2/withdraw");
        assertStatus(200, withdrawn);
        assertTrue(withdrawn.body().contains("\"status\":\"WITHDRAWN\"") && withdrawn.body().contains("\"projects\":[]"));
        assertTrue(call("u-maria", "GET", "my/applications").body().contains("techno-sfera-v1"));
    }

    @Test
    @DisplayName("ВІ-03 UC34: охоронна умова T2, редагування, публікація; не член команди → 403; стан не змінюється")
    void publishDraftThroughUi() throws Exception {
        var rejected = call("u-andrii", "POST", "vacancies/techno-sfera-v4/events/PUBLISH");
        assertStatus(409, rejected);
        assertTrue(rejected.body().contains("T2"), rejected.body());
        assertStatus(403, call("u-maria", "POST", "vacancies/techno-sfera-v4/events/PUBLISH"));
        assertStatus(403, call("u-maria", "POST", "vacancies/techno-sfera-v4/edit", "title", "Хак"));

        assertStatus(200, call("u-andrii", "POST", "vacancies/techno-sfera-v4/edit",
                "description", "Аналіз даних продукту: SQL, Python, дашборди в Metabase, A/B-тести й робота з командою продукту.",
                "payFrom", "1800", "payTo", "2600", "skills", "Python, SQL"));
        var published = call("u-andrii", "POST", "vacancies/techno-sfera-v4/events/PUBLISH");
        assertStatus(200, published);
        assertTrue(published.body().contains("\"state\":\"OPEN\"") && published.body().contains("\"moderation\":\"APPROVED\""));
        assertStatus(409, call("u-andrii", "POST", "vacancies/techno-sfera-v4/events/PUBLISH"));
        assertStatus(403, call("u-andrii", "POST", "vacancies/techno-sfera-v4/events/CLOSE_EXPIRED"));
    }

    @Test
    @DisplayName("ВІ-04 UC34: кошик — T7, T8 з історією H*, T9 лише адміністратор або через 60 днів")
    void trashFlow() throws Exception {
        assertStatus(200, call("u-olena", "POST", "vacancies/techno-sfera-v5/events/DELETE"));
        var trash = call("u-olena", "GET", "vacancies/techno-sfera-v5");
        assertTrue(trash.body().contains("\"state\":\"TRASH\"") && trash.body().contains("\"trashCopy\":true"));
        var restored = call("u-olena", "POST", "vacancies/techno-sfera-v5/events/RESTORE");
        assertTrue(restored.body().contains("\"state\":\"CLOSED\""), "H*: повернулася в «Закрита»");

        assertStatus(200, call("u-olena", "POST", "vacancies/techno-sfera-v5/events/DELETE"));
        var tooEarly = call("u-olena", "POST", "vacancies/techno-sfera-v5/events/ERASE");
        assertStatus(409, tooEarly);
        assertTrue(tooEarly.body().contains("60 днів"));
        assertStatus(403, call("u-maria", "POST", "vacancies/techno-sfera-v5/events/ERASE"));
        assertStatus(200, call("u-admin", "POST", "vacancies/techno-sfera-v5/events/ERASE"));
        assertStatus(404, call("u-olena", "GET", "vacancies/techno-sfera-v5"));
    }

    @Test
    @DisplayName("ВІ-05 UC33: код листом, невірний код → 409, верифікація; не власник → 403")
    void verifyCompany() throws Exception {
        assertStatus(403, call("u-maria", "POST", "companies/kod-lab/verification/request"));
        assertStatus(200, call("u-ivan", "POST", "companies/kod-lab/verification/request"));
        Matcher m = Pattern.compile("Ваш код: (\\d{6})").matcher(call("u-ivan", "GET", "notifications").body());
        assertTrue(m.find(), "лист з кодом у скриньці");
        String code = m.group(1);
        String wrong = code.equals("000000") ? "111111" : "000000";
        assertStatus(409, call("u-ivan", "POST", "companies/kod-lab/verification/confirm", "code", wrong));
        var ok = call("u-ivan", "POST", "companies/kod-lab/verification/confirm", "code", code);
        assertStatus(200, ok);
        assertTrue(ok.body().contains("\"verified\":true"));
        assertTrue(call("u-ivan", "GET", "notifications").body().contains("COMPANY_VERIFIED"));
        assertStatus(409, call("u-ivan", "POST", "companies/kod-lab/verification/request"));
    }

    @Test
    @DisplayName("ВІ-06 UC32: створення компанії, запрошення до команди, прийняття; повторне запрошення відхилено")
    void createCompanyAndTeam() throws Exception {
        assertStatus(400, call("u-maria", "POST", "companies", "slug", "Погано!", "name", "X", "type", "startup"));
        assertStatus(201, call("u-maria", "POST", "companies", "slug", "maria-studio", "name", "Студія Марії", "type", "startup"));
        assertStatus(400, call("u-ivan", "POST", "companies", "slug", "maria-studio", "name", "Дубль", "type", "startup"));
        assertStatus(403, call("u-ivan", "POST", "companies/maria-studio/members", "userId", "u-ivan", "role", "ADMIN"));
        assertStatus(201, call("u-maria", "POST", "companies/maria-studio/members", "userId", "u-ivan", "role", "RECRUITER"));
        assertStatus(400, call("u-maria", "POST", "companies/maria-studio/members", "userId", "u-ivan", "role", "RECRUITER"));
        assertTrue(call("u-ivan", "GET", "notifications").body().contains("COMPANY_INVITE"));
        assertStatus(403, call("u-ivan", "POST", "companies/maria-studio/vacancies", "title", "Ще не в команді", "kind", "JOB"));
        assertStatus(200, call("u-ivan", "POST", "companies/maria-studio/members/respond", "answer", "accept"));
        assertStatus(201, call("u-ivan", "POST", "companies/maria-studio/vacancies", "title", "Дизайнер", "kind", "COLLABORATION"));
        assertTrue(call("u-maria", "GET", "me").body().contains("maria-studio"));
    }

    @Test
    @DisplayName("ВІ-07 UC36: член команди змінює статус відгуку, кандидат отримує сповіщення; відкликаний не змінюється")
    void reviewApplications() throws Exception {
        assertStatus(403, call("u-ivan", "POST", "vacancies/techno-sfera-v1/applications/u-maria/status", "status", "HIRED"));
        var r = call("u-andrii", "POST", "vacancies/techno-sfera-v1/applications/u-maria/status", "status", "SHORTLISTED");
        assertStatus(200, r);
        assertTrue(r.body().contains("\"status\":\"SHORTLISTED\"") && !r.body().contains("\"viewedAt\":null"));
        assertTrue(call("u-maria", "GET", "notifications").body().contains("APPLICATION_STATUS"));
        assertStatus(400, call("u-andrii", "POST", "vacancies/techno-sfera-v1/applications/u-maria/status", "status", "WITHDRAWN"));
        assertStatus(200, call("u-maria", "POST", "vacancies/techno-sfera-v1/withdraw"));
        assertStatus(409, call("u-andrii", "POST", "vacancies/techno-sfera-v1/applications/u-maria/status", "status", "HIRED"));
    }

    @Test
    @DisplayName("ВІ-08 UC34 А1: вакансія неверифікованої компанії на модерації; схвалення адміністратором робить її видимою")
    void moderation() throws Exception {
        assertStatus(403, call("u-maria", "GET", "moderation"));
        assertTrue(call("u-admin", "GET", "moderation").body().contains("kod-lab-v1"));
        assertStatus(200, call("u-admin", "POST", "moderation/kod-lab-v1", "decision", "APPROVED"));
        assertTrue(call("u-maria", "GET", "vacancies").body().contains("kod-lab-v1"));
        assertTrue(call("u-ivan", "GET", "notifications").body().contains("VACANCY_APPROVED"));
    }

    @Test
    @DisplayName("ВІ-09 UC41 → UC42: через 61 день щоденне обслуговування виконує T4 для відкритих вакансій")
    void dailyMaintenance() throws Exception {
        assertTrue(call("u-maria", "POST", "system/daily").body().contains("\"expired\":0"));
        assertStatus(200, call("u-maria", "POST", "system/advance", "days", "61"));
        // відкриті: techno-sfera-v1…v3 і kod-lab-v1 (на модерації, але в стані «Відкрита»)
        assertTrue(call("u-maria", "POST", "system/daily").body().contains("\"expired\":4"));
        var v = call("u-olena", "GET", "vacancies/techno-sfera-v1");
        assertTrue(v.body().contains("\"state\":\"EXPIRED\"") && v.body().contains("CLOSE_EXPIRED -> EXPIRED"));
        assertTrue(call("u-olena", "GET", "notifications").body().contains("VACANCY_EXPIRED"));
        assertStatus(200, call("u-olena", "POST", "vacancies/techno-sfera-v1/events/EXTEND"));
        assertTrue(call("u-maria", "GET", "vacancies").body().contains("techno-sfera-v1"), "T6: знову відкрита");
    }

    @Test
    @DisplayName("ВІ-10 Без користувача — 401; невідомий маршрут — 404; статичні файли лише з каталогу web")
    void errorsAndStatic() throws Exception {
        assertStatus(401, call(null, "GET", "me"));
        assertStatus(404, call("u-maria", "GET", "nothing/here"));
        var traversal = http.send(HttpRequest.newBuilder(URI.create(base + "/..%2Fpom.xml")).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(404, traversal.statusCode());
        var css = http.send(HttpRequest.newBuilder(URI.create(base + "/styles.css")).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, css.statusCode());
    }
}
