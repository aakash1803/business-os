package com.businessos.tenant;

import java.time.Instant;

/** The signed-in person's own details within one business. */
public record MyProfileResponse(
        String fullName,
        String email,
        TenantRole role,
        String phone,
        String address,
        String city,
        String state,
        String pincode,
        Instant joinedAt) {}
