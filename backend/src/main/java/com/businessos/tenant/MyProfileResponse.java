package com.businessos.tenant;

import java.util.List;
import java.util.UUID;
import java.time.Instant;

/** The signed-in person's own details within one business. */
public record MyProfileResponse(
        UUID membershipId,
        String fullName,
        String email,
        TenantRole role,
        List<RoleRef> roles,
        String phone,
        String address,
        String city,
        String state,
        String pincode,
        Instant joinedAt) {}
