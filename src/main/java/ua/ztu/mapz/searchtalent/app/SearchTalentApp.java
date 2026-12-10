package ua.ztu.mapz.searchtalent.app;

import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.concurrent.Executors;

/**
 * Контейнер «Серверний застосунок» (Лаб. 9) для модуля «Найм»: вебінтерфейс і JSON API.
 * <pre>
 * GET  /health   — перевірка працездатності (Docker HEALTHCHECK і CI)
 * GET  /         — вебінтерфейс (src/main/resources/web): екрани UC32–UC36, UC41/UC42
 * /api/…         — JSON API ({@link WebApi})
 * </pre>
 * Дані — у пам'яті з демонстраційним наповненням ({@link HiringStore#demo}); журнал переходів —
 * у пам'яті або в PostgreSQL, якщо задано DB_URL.
 */
public class SearchTalentApp {
    private final HiringStore store;

    public SearchTalentApp(VacancyEventLog log, Clock clock) {
        this.store = HiringStore.demo(clock, log);
    }

    public static void main(String[] args) throws IOException {
        String dbUrl = System.getenv("DB_URL");
        VacancyEventLog log = (dbUrl == null || dbUrl.isBlank())
                ? new InMemoryVacancyEventLog()
                : new JdbcVacancyEventLog(dbUrl, System.getenv("DB_USER"), System.getenv("DB_PASSWORD"));
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        new SearchTalentApp(log, Clock.systemUTC()).start(port);
        System.out.println("SearchTalent (модуль «Найм») запущено: http://localhost:" + port
                + (dbUrl == null || dbUrl.isBlank() ? " (журнал у пам'яті)" : " (PostgreSQL)"));
    }

    public HttpServer start(int port) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/health", ex -> WebApi.send(ex, 200, "text/plain; charset=utf-8",
                "OK".getBytes(StandardCharsets.UTF_8)));
        new WebApi(store).register(server);
        server.setExecutor(Executors.newFixedThreadPool(4));
        server.start();
        return server;
    }

    HiringStore store() { return store; }
}
