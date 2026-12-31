package com.studytracker.controller;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.SessionScope;

@Component
@SessionScope
public class StudyRecordDeleteConfirmations {
    private static final int LIMIT = 200;
    private record Target(long id, Instant updatedAt) {}

    private final LinkedHashMap<String, Target> pending = new LinkedHashMap<>();

    public synchronized String issue(long id, Instant updatedAt) {
        if (pending.size() >= LIMIT) {
            pending.pollFirstEntry();
        }
        String value = UUID.randomUUID().toString();
        pending.put(value, new Target(id, updatedAt));
        return value;
    }

    public synchronized Instant consume(long id, String value) {
        Target target = pending.remove(value);
        return target != null && target.id() == id ? target.updatedAt() : null;
    }
}
