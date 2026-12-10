package ua.ztu.mapz.searchtalent.app;

import ua.ztu.mapz.searchtalent.notifications.NotificationType;
import ua.ztu.mapz.searchtalent.notifications.Notifier;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Сповіщення в застосунку (реалізація порту {@link Notifier} модуля «Сповіщення») і поштова скринька,
 * що заміняє зовнішню систему Resend у демо: лист з кодом верифікації (UC33, крок 5) потрапляє сюди.
 */
public class Inbox implements Notifier {
    /** Запис скриньки: сповіщення ({@code type ≠ null}) або лист ({@code subject ≠ null}). */
    public static final class Entry {
        final long id;
        final NotificationType type;
        final String objectId;
        final String subject;
        final String body;
        final Instant at;
        boolean read;

        Entry(long id, NotificationType type, String objectId, String subject, String body, Instant at) {
            this.id = id;
            this.type = type;
            this.objectId = objectId;
            this.subject = subject;
            this.body = body;
            this.at = at;
        }

        Map<String, Object> toJson() {
            return Json.obj("id", id, "kind", type == null ? "mail" : "notification", "type", type,
                    "objectId", objectId, "subject", subject, "body", body, "at", at, "read", read);
        }
    }

    private final Clock clock;
    private final Map<String, List<Entry>> byUser = new HashMap<>();
    private long seq;

    public Inbox(Clock clock) { this.clock = clock; }

    @Override
    public synchronized void notify(String recipientId, NotificationType type, String objectId) {
        add(recipientId, new Entry(++seq, type, objectId, null, null, clock.instant()));
    }

    /** Лист (емуляція Resend). */
    public synchronized void mail(String recipientId, String subject, String body) {
        add(recipientId, new Entry(++seq, null, null, subject, body, clock.instant()));
    }

    private void add(String recipientId, Entry e) {
        byUser.computeIfAbsent(recipientId, k -> new ArrayList<>()).add(0, e);
    }

    public synchronized List<Map<String, Object>> of(String userId) {
        return byUser.getOrDefault(userId, List.of()).stream().map(Entry::toJson).toList();
    }

    public synchronized long unread(String userId) {
        return byUser.getOrDefault(userId, List.of()).stream().filter(e -> !e.read).count();
    }

    public synchronized void markAllRead(String userId) {
        byUser.getOrDefault(userId, List.of()).forEach(e -> e.read = true);
    }
}
