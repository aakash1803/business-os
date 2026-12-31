package com.businessos.sales;

import com.businessos.lead.PaymentConfirmed;
import com.businessos.lead.SaleTerms;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Opens the delivery work of a confirmed sale, carrying on the job that made the sample. */
@Component
@Profile("!test")
class DeliveryOnPayment {

    private final JobRepository jobs;
    private final JobStepRepository steps;

    DeliveryOnPayment(JobRepository jobs, JobStepRepository steps) {
        this.jobs = jobs;
        this.steps = steps;
    }

    @EventListener
    void on(PaymentConfirmed event) {
        SaleTerms terms = event.terms();
        if (terms == null) {
            return;
        }
        Job sample = jobs.findOpenUnpaid(event.leadId()).orElse(null);
        Job job = sample != null
                ? sample
                : jobs.save(new Job(event.tenantId(), event.leadId(), terms.planName()));
        job.paidBy(event.paymentId(), terms.planName());
        // Generated work already lists everything that was agreed.
        if (job.getTerms() != null) {
            return;
        }
        // A plan with no services still has to be delivered.
        List<SaleTerms.Step> sold = terms.steps().isEmpty()
                ? List.of(new SaleTerms.Step("Deliver to the client", null, null, null, false))
                : terms.steps();
        // The sample's own steps are already there, finished or not.
        List<SaleTerms.Step> wanted = sample == null
                ? sold
                : sold.stream().filter(step -> !step.beforePayment()).toList();
        int next = steps.findAllByJobIdOrderByPosition(job.getId()).size();
        for (SaleTerms.Step step : wanted) {
            steps.save(new JobStep(event.tenantId(), job.getId(), next++, step));
        }
    }
}
