package com.businessos.paypage;

import java.util.UUID;

/** A null account takes the employee's account away. */
public record AssignAccountRequest(UUID accountId) {}
