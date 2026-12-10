package ua.ztu.mapz.searchtalent.app;

import ua.ztu.mapz.searchtalent.hiring.TrashCopyStore;
import ua.ztu.mapz.searchtalent.hiring.Vacancy;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Сховище копій вакансій у кошику: entry / зберегтиКопію(), exit / видалитиКопію() стану «Кошик» (Лаб. 5).
 * Копія — назва й опис на момент видалення; вебінтерфейс показує, що копію збережено.
 */
public class InMemoryTrashCopyStore implements TrashCopyStore {
    private final Map<String, String> copies = new ConcurrentHashMap<>();

    @Override
    public void saveCopy(Vacancy vacancy) {
        copies.put(vacancy.getId(), vacancy.getTitle() + "\n" + vacancy.getDescription());
    }

    @Override
    public void deleteCopy(Vacancy vacancy) {
        copies.remove(vacancy.getId());
    }

    public boolean hasCopy(String vacancyId) { return copies.containsKey(vacancyId); }
}
