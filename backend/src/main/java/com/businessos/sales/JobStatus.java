package com.businessos.sales;

/** The columns of the work board. */
public enum JobStatus {
    TODO("To do"),
    IN_PROGRESS("In progress"),
    REVIEW("Review"),
    RUNNING("Running"),
    DONE("Done"),
    CANCELLED("Cancelled");

    private final String label;

    JobStatus(String label) {
        this.label = label;
    }

    String label() {
        return label;
    }
}
