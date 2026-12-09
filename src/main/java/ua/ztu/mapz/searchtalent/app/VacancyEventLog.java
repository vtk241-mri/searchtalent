package ua.ztu.mapz.searchtalent.app;

import java.util.List;

/** Журнал переходів вакансій (таблиця hiring.vacancy_events контейнера «База даних», Лаб. 9). */
public interface VacancyEventLog {
    void append(String vacancyId, String event, String newState);

    List<String> history(String vacancyId);
}
