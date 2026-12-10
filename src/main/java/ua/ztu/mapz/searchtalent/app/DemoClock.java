package ua.ztu.mapz.searchtalent.app;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * Годинник застосунку зі зсувом уперед (AGENTS.md, «Вебінтерфейс»): дає змогу показати переходи,
 * що залежать від часу, — T4 [дійснаДо ≤ зараз] і T9 [минуло 60 днів] — без очікування.
 */
public class DemoClock extends Clock {
    private final Clock base;
    private volatile Duration offset = Duration.ZERO;

    public DemoClock(Clock base) { this.base = base; }

    /** Зсунути час уперед на {@code days} днів (лише вперед: час не повертається назад). */
    public void advanceDays(int days) {
        if (days < 1 || days > 365) throw new IllegalArgumentException("Зсув — від 1 до 365 днів");
        offset = offset.plusDays(days);
    }

    public long offsetDays() { return offset.toDays(); }

    @Override public Instant instant() { return base.instant().plus(offset); }
    @Override public ZoneId getZone() { return ZoneOffset.UTC; }
    @Override public Clock withZone(ZoneId zone) { return this; }
}
