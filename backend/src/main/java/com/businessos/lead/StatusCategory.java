package com.businessos.lead;

/** What a status means to the application, whatever the business calls it. */
public enum StatusCategory {
    /** Still being worked; needs a next call date. */
    OPEN,
    WON,
    LOST,
    INVALID,
    DO_NOT_CONTACT
}
