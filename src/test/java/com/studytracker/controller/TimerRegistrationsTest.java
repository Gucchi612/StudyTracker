package com.studytracker.controller;

import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TimerRegistrationsTest {
    private final TimerRegistrations registry = new TimerRegistrations();
    private final UUID id = UUID.randomUUID();

    @Test
    void onlyOneConcurrentSubmit() {
        var ticket = registry.issue(id);
        assertEquals(ticket, registry.issue(id));
        assertEquals(1, IntStream.range(0, 50).parallel().filter(i -> registry.begin(id,ticket)).count());
        assertNull(registry.issue(id));
        registry.finish(id, TimerRegistrations.State.SAVED);
        assertFalse(registry.begin(id,ticket));
        assertEquals(TimerRegistrations.State.SAVED,registry.status(id));
    }

    @Test
    void sessionLossAndWrongTicket() {
        var ticket = registry.issue(id);
        assertFalse(registry.begin(id,UUID.randomUUID()));
        var other = new TimerRegistrations();
        assertFalse(other.begin(id,ticket));
        assertEquals(TimerRegistrations.State.UNKNOWN,other.status(id));
    }

    @Test
    void boundedAndProcessingRetained() {
        for (int i = 0; i < 200; i++) {
            var key = UUID.randomUUID();
            assertTrue(registry.begin(key,registry.issue(key)));
        }
        assertNull(registry.issue(id));
    }
}
