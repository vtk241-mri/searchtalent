package ua.ztu.mapz.searchtalent.hiring;

/**
 * Подію відхилено: у поточному стані немає переходу (прихований шлях) або охоронна умова хибна.
 * Стан вакансії не змінюється.
 */
public class TransitionRejectedException extends RuntimeException {
    private final VacancyState state;
    private final VacancyEvent event;
    private final String reason;

    public TransitionRejectedException(VacancyState state, VacancyEvent event, String reason) {
        super("Подію " + event + " відхилено в стані " + state + ": " + reason);
        this.state = state;
        this.event = event;
        this.reason = reason;
    }

    public VacancyState getState() { return state; }
    public VacancyEvent getEvent() { return event; }
    public String getReason() { return reason; }
}
