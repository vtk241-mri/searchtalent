package ua.ztu.mapz.searchtalent.shared;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * Обмеження частоти (модуль «Спільне», Лаб. 9) — служба BPMN «Перевірити ліміт частоти»
 * і шлюз «Ліміт вичерпано (5 спроб за хв)?» (Лаб. 10).
 * Ковзне вікно: у межах {@code window} дозволено не більше {@code limit} прийнятих спроб на ключ.
 */
public class RateLimiter {
    private final int limit;
    private final Duration window;
    private final Clock clock;
    private final Map<String, Deque<Instant>> attempts = new HashMap<>();

    public RateLimiter(int limit, Duration window, Clock clock) {
        if (limit < 1) throw new IllegalArgumentException("Ліміт має бути додатним");
        this.limit = limit;
        this.window = window;
        this.clock = clock;
    }

    /** Повертає {@code true}, якщо спробу прийнято (і враховано), {@code false} — ліміт вичерпано. */
    public synchronized boolean tryAcquire(String key) {
        Instant now = clock.instant();
        Deque<Instant> q = attempts.computeIfAbsent(key, k -> new ArrayDeque<>());
        while (!q.isEmpty() && !q.peekFirst().plus(window).isAfter(now)) {
            q.pollFirst();
        }
        if (q.size() >= limit) {
            return false;
        }
        q.addLast(now);
        return true;
    }
}
