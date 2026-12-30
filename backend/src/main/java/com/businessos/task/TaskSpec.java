package com.businessos.task;

/** The parts of a template that a task copies. Stored as JSON. */
public final class TaskSpec {

    private TaskSpec() {}

    public enum FieldKind {
        TEXT,
        NUMBER,
        DATE,
        LINK
    }

    /** What an action does besides being recorded. */
    public enum Behaviour {
        SEND_PLAN,
        TAKE_PAYMENT,
        LOG
    }

    public record Field(String label, FieldKind kind, boolean required) {}

    public record FieldValue(String label, FieldKind kind, boolean required, String value) {}

    public record Action(String name, Behaviour behaviour) {}
}
