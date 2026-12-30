package com.businessos.tenant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record SignNdaRequest(
        @NotNull UUID versionId,
        @NotBlank(message = "Type your full name to sign") @Size(max = 200) String typedName) {}
