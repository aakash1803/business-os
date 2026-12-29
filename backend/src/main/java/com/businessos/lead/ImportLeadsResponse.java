package com.businessos.lead;

import java.util.List;

public record ImportLeadsResponse(
        int added, int duplicate, int invalid, List<String> invalidNumbers) {}
