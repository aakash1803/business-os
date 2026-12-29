package com.businessos.lead;

public enum TaskState {
    PENDING,
    DONE,
    /** Not finished that day; a later day's list has it again. */
    CARRIED,
    /** No longer this person's. */
    MOVED
}
