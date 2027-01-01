package com.studytracker.controller;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.SessionScope;

@Component
@SessionScope
public class DeleteConfirmations {
    private static final int LIMIT = 200;
    public enum Kind { CERTIFICATION, STUDY_RECORD, MATERIAL }
    private record Target(Kind kind, long id, Instant updatedAt) {}

    private final LinkedHashMap<String, Target> pending = new LinkedHashMap<>();

    public synchronized String issue(Kind kind, long id, Instant updatedAt) {
        if (pending.size() >= LIMIT) {
            pending.pollFirstEntry();
        }
        String value = UUID.randomUUID().toString();
        pending.put(value, new Target(kind, id, updatedAt));
        return value;
    }

    public synchronized Instant consume(Kind kind, long id, List<String> values) {
        if (values == null || values.size() != 1) {
            return null;
        }
        Target target = pending.remove(values.getFirst());
        return target != null && target.kind() == kind && target.id() == id ? target.updatedAt() : null;
    }
}
