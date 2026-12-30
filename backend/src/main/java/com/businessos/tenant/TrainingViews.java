package com.businessos.tenant;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What the training screens show. */
public final class TrainingViews {

    private TrainingViews() {}

    /** The items of one role, for whoever manages training. */
    public record RoleTraining(UUID roleId, String roleName, List<Item> items) {}

    public record Item(UUID itemId, String title, String url, String fileName, boolean required) {}

    /** One person's training. */
    public record Mine(int done, int total, int requiredLeft, List<Step> steps) {}

    public record Step(
            UUID itemId,
            String roleName,
            String title,
            String url,
            String fileName,
            boolean required,
            Instant completedAt,
            /** Every earlier item of the same role is done. */
            boolean open) {}

    public record Person(UUID membershipId, String name, Mine training) {}
}
