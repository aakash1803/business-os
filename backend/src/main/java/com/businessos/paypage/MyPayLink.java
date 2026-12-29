package com.businessos.paypage;

/** An employee's link; the token is null until the owner gives them an account. */
public record MyPayLink(String token, String accountName) {}
