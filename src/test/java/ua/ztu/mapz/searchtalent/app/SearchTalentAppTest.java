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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Контейнер «Серверний застосунок» (Лаб. 9) — ті самі перевірки, що й димовий тест розгортання в CI
 * (ci/deploy.ps1), але з журналом у пам'яті.
 */
class SearchTalentAppTest {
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

    private HttpResponse<String> call(String method, String path, String form) throws Exception {
        var req = HttpRequest.newBuilder(URI.create(base + path)).header("X-User", "u-olena")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .method(method, form == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(form))
                .build();
        return http.send(req, HttpResponse.BodyHandlers.ofString());
    }

    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }

    @Test
    @DisplayName("Димовий тест: /health, вебінтерфейс, T2 через API (охоронна умова й успіх), журнал, прихований шлях → 409")
    void smoke() throws Exception {
        assertEquals(200, call("GET", "/health", null).statusCode());
        var page = call("GET", "/", null);
        assertEquals(200, page.statusCode());
        assertTrue(page.body().contains("SearchTalent"));
        assertEquals(200, call("GET", "/app.js", null).statusCode());

        var guard = call("POST", "/api/vacancies/techno-sfera-v4/events/PUBLISH", null);
        assertEquals(409, guard.statusCode(), "Чернетка з коротким описом: охоронна умова T2 хибна");

        var created = call("POST", "/api/companies/techno-sfera/vacancies", "kind=FREELANCE&title=Smoke&description="
                + enc("Smoke test vacancy created by the deployment pipeline to check the state machine over HTTP."));
        assertEquals(201, created.statusCode(), created.body());
        String id = created.body().replaceAll("(?s)^\\{\"id\":\"([^\"]+)\".*", "$1");

        var published = call("POST", "/api/vacancies/" + id + "/events/PUBLISH", null);
        assertEquals(200, published.statusCode(), published.body());
        assertTrue(published.body().contains("\"state\":\"OPEN\""), published.body());

        assertEquals(409, call("POST", "/api/vacancies/" + id + "/events/RESTORE", null).statusCode(),
                "Відкрита × відновити — прихований шлях");
        assertEquals(400, call("POST", "/api/vacancies/" + id + "/events/FLY", null).statusCode());

        var state = call("GET", "/api/vacancies/" + id, null);
        assertTrue(state.body().contains("PUBLISH -> OPEN"), state.body());
        assertFalse(state.body().contains("RESTORE ->"), "відхилена подія не потрапляє в журнал");
    }
}
