package com.businessos.lead;

/** Why a task is on the day's list, in the order the list shows them. */
public enum TaskKind {
    FOLLOW_UP,
    CARRIED,
    NEW,
    /** A lead from an ad, added on top of the daily count. */
    AD
}
