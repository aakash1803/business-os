package com.businessos.tenant;

/** What an employee may be allowed to do. The owner always has all of them. */
public enum Permission {
    /** See every lead and the team's progress. */
    LEADS_VIEW_ALL,
    /** Upload, assign and share out leads. Includes seeing them. */
    LEADS_MANAGE,
    /** Manage customers, catalogue and orders. */
    RECORDS_MANAGE,
    REVENUE_VIEW,
    /** Set training and see everyone\'s progress. */
    TRAINING_MANAGE,
    /** Define task templates and give tasks to employees. */
    TASKS_ASSIGN
}
