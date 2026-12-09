package ua.ztu.mapz.searchtalent.moderation;

/**
 * Інтерфейс «Модерований» (Лаб. 2, рис. 6; ADR-001): модуль «Модерація» не знає конкретних об'єктів,
 * їх реалізують модулі «Найм» і «Контент».
 * {@code отриматиВласника(): Користувач} повертає ідентифікатор, бо «Модерація» не залежить від «Профілів».
 */
public interface Moderated {
    /** отриматиВласника() */
    String ownerId();

    /** типОбʼєкта() */
    String objectType();

    /** застосуватиРішення(р, примітка) */
    void applyDecision(ModerationStatus decision, String note);

    ModerationStatus getModerationStatus();
}
