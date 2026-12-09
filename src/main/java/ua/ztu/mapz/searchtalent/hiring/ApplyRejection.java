package ua.ztu.mapz.searchtalent.hiring;

/**
 * Тип ВІДПОВІДЬ Z-специфікації (Лаб. 7) без значення «успіх»: причини, з яких повна операція
 * «ВідгукнутисяПовна» відмовляє.
 */
public enum ApplyRejection {
    VACANCY_NOT_OPEN,   // вакансіяНеВідкрита
    OWN_COMPANY,        // власнаКомпанія
    ALREADY_APPLIED,    // вжеВідгукувався
    INVALID_PROJECTS    // невірніПроєкти
}
