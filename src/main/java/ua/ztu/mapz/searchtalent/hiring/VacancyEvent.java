package ua.ztu.mapz.searchtalent.hiring;

/** Події діаграми станів «Вакансія» (рядки таблиці «стан × подія», Лаб. 10, розд. 4.2). */
public enum VacancyEvent {
    PUBLISH,        // опублікувати()
    CLOSE,          // закрити()
    CLOSE_EXPIRED,  // закритиПрострочені()
    EXTEND,         // продовжити()
    DELETE,         // видалити()
    RESTORE,        // відновити()
    ERASE           // стерти()
}
