package com.businessos.task;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** What the task screens show. */
public final class TaskViews {

    private TaskViews() {}

    public record Template(
            UUID id,
            String title,
            WorkKind kind,
            List<TaskSpec.Field> fields,
            List<TaskSpec.Action> actions,
            BigDecimal incentive) {}

    public record Employee(UUID membershipId, String name) {}

    public record Day(LocalDate date, LocalDate today, List<View> tasks) {}

    /** {@code total} and {@code done} count the numbers of a calling task. */
    public record View(
            UUID id,
            WorkKind kind,
            String title,
            String details,
            List<TaskSpec.FieldValue> fields,
            List<TaskSpec.Action> actions,
            LocalDate date,
            TaskStatus status,
            boolean overdue,
            int total,
            int done,
            List<Event> history,
            BigDecimal incentive,
            IncentiveState incentiveState) {}

    public record Event(TaskEventType type, String text, String by, Instant at) {}

    /** Everyone's tasks on one day, without their details. */
    public record MemberDay(UUID membershipId, List<Item> tasks) {}

    public record Item(
            UUID id,
            WorkKind kind,
            String title,
            TaskStatus status,
            boolean overdue,
            int total,
            int done) {}

    public record Created(UUID taskId, int added, int skipped) {}
}
