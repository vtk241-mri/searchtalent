package ua.ztu.mapz.searchtalent.app;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import ua.ztu.mapz.searchtalent.hiring.Company;
import ua.ztu.mapz.searchtalent.hiring.TransitionRejectedException;
import ua.ztu.mapz.searchtalent.hiring.Vacancy;
import ua.ztu.mapz.searchtalent.hiring.VacancyEvent;
import ua.ztu.mapz.searchtalent.hiring.VacancyKind;
import ua.ztu.mapz.searchtalent.profiles.User;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Мінімальний серверний застосунок (контейнер «Серверний застосунок», Лаб. 9) для модуля «Найм».
 * <pre>
 * GET  /health                    — перевірка працездатності (Docker HEALTHCHECK і CI)
 * POST /vacancies/{id}/{подія}    — подія діаграми станів вакансії (PUBLISH, CLOSE, EXTEND, DELETE, …)
 * GET  /vacancies/{id}            — поточний стан і журнал переходів
 * </pre>
 * Вакансія з невідомим id створюється чернеткою демонстраційної верифікованої компанії.
 */
public class SearchTalentApp {
    private final Map<String, Vacancy> vacancies = new ConcurrentHashMap<>();
    private final VacancyEventLog log;
    private final User recruiter = new User("u-recruiter", "Демо-рекрутер");
    private final Company company;

    public SearchTalentApp(VacancyEventLog log, Clock clock) {
        this.log = log;
        this.company = new Company("demo", "Демо-компанія", "product", recruiter, clock);
        company.verifyByDomain(company.requestDomainVerification());
    }

    public static void main(String[] args) throws IOException {
        String dbUrl = System.getenv("DB_URL");
        VacancyEventLog log = (dbUrl == null || dbUrl.isBlank())
                ? new InMemoryVacancyEventLog()
                : new JdbcVacancyEventLog(dbUrl, System.getenv("DB_USER"), System.getenv("DB_PASSWORD"));
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        new SearchTalentApp(log, Clock.systemUTC()).start(port);
        System.out.println("SearchTalent (модуль «Найм») запущено на порту " + port
                + (dbUrl == null || dbUrl.isBlank() ? " (журнал у пам'яті)" : " (PostgreSQL)"));
    }

    public HttpServer start(int port) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/health", ex -> send(ex, 200, "OK"));
        server.createContext("/vacancies/", this::handleVacancy);
        server.start();
        return server;
    }

    private void handleVacancy(HttpExchange ex) throws IOException {
        String[] parts = ex.getRequestURI().getPath().split("/");   // ["", "vacancies", id, подія?]
        if (parts.length < 3) { send(ex, 404, "Не знайдено"); return; }
        String id = parts[2];
        Vacancy vacancy = vacancies.computeIfAbsent(id, k -> demoDraft());
        if ("POST".equals(ex.getRequestMethod()) && parts.length == 4) {
            VacancyEvent event;
            try {
                event = VacancyEvent.valueOf(parts[3]);
            } catch (IllegalArgumentException e) {
                send(ex, 400, "Невідома подія: " + parts[3]); return;
            }
            try {
                vacancy.fire(event, recruiter);
                log.append(id, event.name(), vacancy.getState().name());
            } catch (TransitionRejectedException e) {
                send(ex, 409, e.getMessage()); return;
            }
        }
        send(ex, 200, "{\"state\":\"" + vacancy.getState() + "\",\"history\":\"" + String.join("; ", log.history(id)) + "\"}");
    }

    /** Заповнена чернетка: опис ≥ 80 символів і оплата, тож T2 можливий. */
    private Vacancy demoDraft() {
        Vacancy v = company.createVacancy(recruiter, "Java-розробник (демо)", VacancyKind.JOB);
        v.setDescription("Демонстраційна вакансія модуля «Найм»: шукаємо розробника для підтримки сервісу портфоліо, "
                + "код-рев'ю та написання тестів.");
        v.setPay(1000, 2000);
        return v;
    }

    private static void send(HttpExchange ex, int code, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(code, bytes.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
    }
}
