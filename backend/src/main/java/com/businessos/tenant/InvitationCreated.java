package com.businessos.tenant;

/** An invitation was saved; the raw token exists only here and in the response to the owner. */
public record InvitationCreated(String email, String rawToken) {}
