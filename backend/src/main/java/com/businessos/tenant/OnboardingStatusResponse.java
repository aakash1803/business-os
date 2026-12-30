package com.businessos.tenant;

import java.util.UUID;

/** Where one person stands, so the screen can show the next step. */
public record OnboardingStatusResponse(
        boolean detailsDone,
        boolean aadhaarDone,
        /** Null while the owner has not uploaded an NDA. */
        Nda nda) {

    public record Nda(UUID versionId, int version, String fileName, boolean signed) {}
}
