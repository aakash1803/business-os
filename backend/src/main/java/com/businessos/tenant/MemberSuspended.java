package com.businessos.tenant;

import java.util.UUID;

/** Published when a member is suspended, so their work can be handed back. */
public record MemberSuspended(UUID tenantId, UUID membershipId) {}
