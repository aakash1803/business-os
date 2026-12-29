package com.businessos.paypage;

import java.util.List;

/** What a customer sees. Nothing here comes from the address apart from which link it is. */
public record PublicPayPage(
        String businessName, String payeeName, String upiId, List<PlanView> plans) {}
