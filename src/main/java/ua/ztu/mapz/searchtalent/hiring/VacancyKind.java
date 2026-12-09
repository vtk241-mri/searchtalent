package ua.ztu.mapz.searchtalent.hiring;

/** Перелічення «ВидВакансії» (Лаб. 2, рис. 8). */
public enum VacancyKind {
    JOB,            // робота
    INTERNSHIP,     // стажування
    FREELANCE,      // фриланс
    COLLABORATION;  // співпраця

    /** Для роботи й стажування оплата обов'язкова (другий кон'юнкт охоронної умови T2, Лаб. 10). */
    public boolean requiresPay() {
        return this == JOB || this == INTERNSHIP;
    }
}
