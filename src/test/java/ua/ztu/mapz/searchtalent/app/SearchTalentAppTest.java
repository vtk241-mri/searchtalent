package ua.ztu.mapz.searchtalent.app;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Контейнер «Серверний застосунок» (Лаб. 9) — ті самі перевірки, що й димовий тест розгортання в CI,
 * але з журналом у пам'яті.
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

    private HttpResponse<String> call(String method, String path) throws Exception {
        var req = HttpRequest.newBuilder(URI.create(base + path)).method(method, HttpRequest.BodyPublishers.noBody()).build();
        return http.send(req, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    @DisplayName("Димовий тест: /health, T2 через HTTP, журнал переходів, прихований шлях → 409")
    void smoke() throws Exception {
        assertEquals(200, call("GET", "/health").statusCode());

        var published = call("POST", "/vacancies/v1/PUBLISH");
        assertEquals(200, published.statusCode());
        assertTrue(published.body().contains("\"state\":\"OPEN\""), published.body());

        assertEquals(409, call("POST", "/vacancies/v1/RESTORE").statusCode(), "Відкрита × відновити — прихований шлях");
        assertEquals(400, call("POST", "/vacancies/v1/FLY").statusCode());

        var state = call("GET", "/vacancies/v1");
        assertTrue(state.body().contains("PUBLISH -> OPEN"), state.body());
        assertTrue(!state.body().contains("RESTORE"), "відхилена подія не потрапляє в журнал");
    }
}
