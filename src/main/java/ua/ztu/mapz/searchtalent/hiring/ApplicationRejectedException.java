package ua.ztu.mapz.searchtalent.hiring;

/** Схеми помилок операції «ВідгукнутисяПовна» (Лаб. 7): стан системи не змінюється (ΞНайм). */
public class ApplicationRejectedException extends RuntimeException {
    private final ApplyRejection reason;

    public ApplicationRejectedException(ApplyRejection reason) {
        super("Відгук відхилено: " + reason);
        this.reason = reason;
    }

    public ApplyRejection getReason() { return reason; }
}
