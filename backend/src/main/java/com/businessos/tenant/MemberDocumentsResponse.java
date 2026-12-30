package com.businessos.tenant;

import java.time.Instant;
import java.util.List;

/** An employee's documents, for the owner. */
public record MemberDocumentsResponse(Aadhaar aadhaar, List<Signature> signatures) {

    public record Aadhaar(String fileName, Instant uploadedAt) {}

    public record Signature(int version, String typedName, Instant signedAt, String ipAddress) {}
}
