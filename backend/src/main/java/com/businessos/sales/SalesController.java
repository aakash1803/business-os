package com.businessos.sales;

import com.businessos.auth.AuthenticatedUserPrincipal;
import com.businessos.lead.SaleTerms;
import com.businessos.lead.ServiceType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!test")
@RequestMapping("/api/tenants/{tenantId}/sales")
public class SalesController {

    private final SalesService sales;
    private final JobService jobs;

    public SalesController(SalesService sales, JobService jobs) {
        this.sales = sales;
        this.jobs = jobs;
    }

    public record GstRequest(@NotNull BigDecimal percent) {}

    public record ServiceRequest(
            String name,
            @NotNull ServiceType type,
            String prompt,
            String instructions,
            boolean beforePayment,
            BigDecimal price) {

        public ServiceRequest(
                String name,
                ServiceType type,
                String prompt,
                String instructions,
                boolean beforePayment) {
            this(name, type, prompt, instructions, beforePayment, null);
        }
    }

    public record BreakdownRequest(
            @NotNull List<UUID> serviceIds, @NotNull List<SaleTerms.CostLine> costLines) {}

    public record RejectRequest(String reason) {}

    public record AssignRequest(@NotNull UUID membershipId, @NotNull LocalDate date) {}

    @GetMapping("/setup")
    public SalesViews.Setup setup(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return sales.setup(userId(principal), tenantId);
    }

    @PutMapping("/gst")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void gst(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody GstRequest request) {
        sales.setGst(userId(principal), tenantId, request.percent());
    }

    @PostMapping("/services")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addService(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody ServiceRequest request) {
        sales.saveService(userId(principal), tenantId, null, request);
    }

    @PutMapping("/services/{serviceId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeService(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID serviceId,
            @Valid @RequestBody ServiceRequest request) {
        sales.saveService(userId(principal), tenantId, serviceId, request);
    }

    @DeleteMapping("/services/{serviceId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteService(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID serviceId) {
        sales.deleteService(userId(principal), tenantId, serviceId);
    }

    @PutMapping("/plans/{planId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void breakdown(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID planId,
            @Valid @RequestBody BreakdownRequest request) {
        sales.saveBreakdown(
                userId(principal), tenantId, planId, request.serviceIds(), request.costLines());
    }

    @GetMapping("/on-sale")
    public List<SalesViews.OnSale> onSale(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return sales.onSale(userId(principal), tenantId);
    }

    @GetMapping("/payments")
    public SalesViews.Payments payments(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return sales.payments(userId(principal), tenantId);
    }

    @PostMapping("/payments/{paymentId}/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirm(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID paymentId) {
        sales.confirm(userId(principal), tenantId, paymentId);
    }

    @PostMapping("/payments/{paymentId}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reject(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID paymentId,
            @RequestBody RejectRequest request) {
        sales.reject(userId(principal), tenantId, paymentId, request.reason());
    }

    @GetMapping("/jobs")
    public List<SalesViews.Job> jobs(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return jobs.jobs(userId(principal), tenantId);
    }

    @PostMapping("/steps/{stepId}/assign")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void assign(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID stepId,
            @Valid @RequestBody AssignRequest request) {
        jobs.assign(userId(principal), tenantId, stepId, request.membershipId(), request.date());
    }

    public record SpendRequest(@NotNull java.util.Map<Integer, BigDecimal> actual) {}

    @PutMapping("/jobs/{jobId}/spend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void spend(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID jobId,
            @Valid @RequestBody SpendRequest request) {
        jobs.recordSpend(userId(principal), tenantId, jobId, request.actual());
    }

    private static UUID userId(AuthenticatedUserPrincipal principal) {
        return AuthenticatedUserPrincipal.requireUserId(principal);
    }
}
