package com.businessos.lead;

import jakarta.validation.constraints.NotBlank;

public record AddAdLeadRequest(@NotBlank(message = "Phone number is required") String phone) {}
