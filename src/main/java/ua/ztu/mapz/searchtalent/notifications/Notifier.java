package ua.ztu.mapz.searchtalent.notifications;

/**
 * Порт модуля «Сповіщення» (Лаб. 9): створити сповіщення користувачу.
 * Отримувача передано ідентифікатором, бо «Сповіщення» не може залежати від «Профілів» (діаграма модулів).
 */
@FunctionalInterface
public interface Notifier {
    void notify(String recipientId, NotificationType type, String objectId);

    /** Нічого не надсилає (за замовчуванням). */
    Notifier NONE = (recipientId, type, objectId) -> { };
}
