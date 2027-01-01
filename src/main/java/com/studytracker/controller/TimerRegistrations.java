package com.studytracker.controller;

import java.util.LinkedHashMap;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.SessionScope;

@Component
@SessionScope
public class TimerRegistrations {
    enum State { READY, PROCESSING, SAVED, REJECTED, UNKNOWN }
    private record Entry(UUID token, State state) {}
    private final LinkedHashMap<UUID, Entry> entries = new LinkedHashMap<>();

    synchronized UUID issue(UUID id) {
        Entry existing = entries.get(id);
        if (existing != null) {
            return existing.state == State.READY ? existing.token : null;
        }
        // 処理中の要求を追い出すと並行登録を許してしまう。
        if (entries.size() >= 200 && !entries.entrySet().removeIf(e -> e.getValue().state == State.REJECTED)) {
            var oldest = entries.entrySet().stream().filter(e -> e.getValue().state != State.PROCESSING).findFirst();
            if (oldest.isEmpty()) return null;
            entries.remove(oldest.get().getKey());
        }
        UUID token = UUID.randomUUID();
        entries.put(id, new Entry(token, State.READY));
        return token;
    }

    synchronized boolean begin(UUID id, UUID token) {
        return entries.replace(id, new Entry(token, State.READY), new Entry(token, State.PROCESSING));
    }

    synchronized void finish(UUID id, State state) {
        entries.put(id, new Entry(null, state));
    }

    synchronized State status(UUID id) {
        Entry entry = entries.get(id);
        return entry == null ? State.UNKNOWN : entry.state;
    }
}
