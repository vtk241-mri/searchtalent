package ua.ztu.mapz.searchtalent.hiring;

/** Дії стану «Кошик» діаграми станів (Лаб. 5): entry / зберегтиКопію(), exit / видалитиКопію(). */
public interface TrashCopyStore {
    /** entry / зберегтиКопію() */
    void saveCopy(Vacancy vacancy);

    /** exit / видалитиКопію() */
    void deleteCopy(Vacancy vacancy);

    TrashCopyStore NONE = new TrashCopyStore() {
        @Override public void saveCopy(Vacancy vacancy) { }
        @Override public void deleteCopy(Vacancy vacancy) { }
    };
}
