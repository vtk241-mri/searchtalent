package ua.ztu.mapz.searchtalent;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** Керований годинник для тестів часових охоронних умов і таймерів. Час — UTC. */
public class MutableClock extends Clock {
    private Instant now;

    public MutableClock(Instant start) { this.now = start; }

    /** Момент «дд.мм.рррр гг:хх:сс» у UTC, як у таблиці тест-кейсів Лаб. 10. */
    public static Instant at(int y, int mo, int d, int h, int mi, int s) {
        return LocalDateTime.of(y, mo, d, h, mi, s).toInstant(ZoneOffset.UTC);
    }

    public void set(Instant instant) { now = instant; }
    public void advance(Duration d) { now = now.plus(d); }

    @Override public Instant instant() { return now; }
    @Override public ZoneId getZone() { return ZoneOffset.UTC; }
    @Override public Clock withZone(ZoneId zone) { return this; }
}
