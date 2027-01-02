package com.businessos.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessos.auth.AuthenticatedUserPrincipal;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.lead.LeadService;
import com.businessos.lead.RecordPaymentRequest;
import com.businessos.lead.SaleTerms;
import com.businessos.lead.ServiceType;
import com.businessos.paypage.PayPageService;
import com.businessos.paypage.PlanRequest;
import com.businessos.task.IncentiveState;
import com.businessos.task.TaskController;
import com.businessos.task.TaskService;
import com.businessos.task.WorkKind;
import com.businessos.tenant.BusinessType;
import com.businessos.tenant.CreateTenantRequest;
import com.businessos.tenant.TenantService;
import com.businessos.tenant.TenantTeamService;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import com.businessos.lead.PaymentStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.mock.web.MockMultipartFile;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** A sale from payment to delivered result. Every test rolls back. */
@SpringBootTest
@ActiveProfiles("integration")
@Transactional
class SalesIntegrationTests {

    @Autowired private AppUserRepository appUserRepository;
    @Autowired private TenantService tenantService;
    @Autowired private TenantTeamService teamService;
    @Autowired private TaskService taskService;
    @Autowired private LeadService leadService;
    @Autowired private PayPageService payPage;
    @Autowired private SalesService sales;
    @Autowired private JobService jobs;
    @Autowired private com.businessos.dashboard.DashboardService dashboard;
    @Autowired private MoneyService money;
    @Autowired private ClientWorkService clientWork;
    @Autowired private CampaignService campaigns;
    @Autowired private IncentiveRepository incentives;
    @Autowired
    private PromptTemplateService prompts;

    @Autowired
    AiHistoryService aiHistory;

    @Autowired private WorkService work;
    @Autowired private jakarta.persistence.EntityManager entityManager;

    @Test
    void aThousandRupeeSaleRunsFromPaymentToDeliveredResult() {
        Business b = business();
        sales.saveService(b.owner, b.tenant, null, service("Make the advert", ServiceType.GENERAL));
        sales.saveService(b.owner, b.tenant, null, service("Run the advert", ServiceType.AD_CAMPAIGN));
        List<UUID> services = sales.setup(b.owner, b.tenant).services().stream()
                .map(SalesViews.Service::id)
                .toList();
        payPage.savePlan(b.owner, b.tenant, null,
                new PlanRequest("Starter", new BigDecimal("1000"), List.of(), null));
        UUID plan = sales.setup(b.owner, b.tenant).plans().get(0).id();
        sales.saveBreakdown(b.owner, b.tenant, plan, services, List.of(
                line("Google Ads", "300", true, false),
                line("Incentive", "10", false, true),
                line("Other", "200", false, false)));

        // A service in a plan cannot be deleted from under it.
        assertThatThrownBy(() -> sales.deleteService(b.owner, b.tenant, services.get(0)))
                .isInstanceOf(ConflictException.class);

        var offered = sales.onSale(b.employee, b.tenant).get(0);
        assertThat(offered.incentive()).isEqualByComparingTo("100");
        assertThat(offered.costs()).extracting(SalesViews.Line::name).containsExactly("Google Ads");
        assertThatThrownBy(() -> sales.setup(b.employee, b.tenant))
                .isInstanceOf(AccessDeniedException.class);

        UUID lead = callingLead(b, "9876500010");
        assertThatThrownBy(() -> leadService.recordPayment(
                b.employee, b.tenant, lead, new RecordPaymentRequest(BigDecimal.ONE, null, null, "UPI-TEST")))
                .isInstanceOf(BadRequestException.class);
        leadService.recordPayment(
                b.employee, b.tenant, lead, new RecordPaymentRequest(null, plan, null, "UPI-TEST"));
        UUID payment = sales.payments(b.owner, b.tenant).waiting().get(0).id();

        sales.confirm(b.owner, b.tenant, payment);
        sales.confirm(b.owner, b.tenant, payment);
        entityManager.flush();
        assertThat(incentives.findAllByTenantId(b.tenant))
                .singleElement()
                .satisfies(row -> assertThat(row.getAmount()).isEqualByComparingTo("100"));
        assertThat(jobs.jobs(b.owner, b.tenant)).hasSize(1);

        var steps = jobs.jobs(b.owner, b.tenant).get(0).steps();
        assertThatThrownBy(() -> jobs.assign(
                b.owner, b.tenant, steps.get(1).id(), b.member, b.today))
                .isInstanceOf(ConflictException.class);
        for (var step : steps) {
            jobs.assign(b.owner, b.tenant, step.id(), b.member, b.today);
            var task = taskService.mine(b.employee, b.tenant, null).tasks().stream()
                    .filter(view -> view.title().startsWith(step.title()))
                    .findFirst()
                    .orElseThrow();
            assertThat(task.details()).contains("Google Ads: ₹300").doesNotContain("Other");
            taskService.setDone(b.employee, b.tenant, task.id(), true);
            // A campaign stays open until it is recorded as completed.
            if (step.type() == ServiceType.AD_CAMPAIGN) {
                campaigns.record(b.employee, b.tenant, step.id(), CampaignStatus.COMPLETED,
                        null, null, null);
                entityManager.flush();
            }
        }
        assertThat(jobs.jobs(b.owner, b.tenant).get(0).done()).isTrue();

        // Hand calculation: 1000 - 152.54 GST - 300 - 200 - 100 incentive.
        var profit = money.profit(b.owner, b.tenant, null, null);
        assertThat(profit.totals().revenue()).isEqualByComparingTo("1000");
        assertThat(profit.totals().gst()).isEqualByComparingTo("152.54");
        assertThat(profit.net()).isEqualByComparingTo("247.46");
        var job = jobs.jobs(b.owner, b.tenant).get(0);
        jobs.recordSpend(b.owner, b.tenant, job.id(),
                java.util.Map.of(job.costs().get(0).line(), new BigDecimal("350")));
        assertThat(money.profit(b.owner, b.tenant, null, null).net())
                .isEqualByComparingTo("197.46");
        assertThatThrownBy(() -> money.profit(b.employee, b.tenant, null, null))
                .isInstanceOf(AccessDeniedException.class);

        // A task incentive counts once approved, and paying settles exactly what was listed.
        UUID bonus = taskService.create(b.owner, b.tenant, new TaskController.NewTask(
                b.member, b.today, null, WorkKind.GENERAL, "Extra", null, null, null, null,
                new BigDecimal("50"))).taskId();
        taskService.setDone(b.employee, b.tenant, bonus, true);
        assertThat(money.mine(b.employee, b.tenant).pending()).isEqualByComparingTo("100");
        money.decide(b.owner, b.tenant, bonus, IncentiveState.APPROVED);
        money.decide(b.owner, b.tenant, bonus, IncentiveState.APPROVED);
        assertThatThrownBy(() -> taskService.setDone(b.employee, b.tenant, bonus, false))
                .isInstanceOf(ConflictException.class);
        var due = money.owed(b.owner, b.tenant).due().get(0);
        assertThat(due.amount()).isEqualByComparingTo("150");
        var ids = due.earnings().stream().map(MoneyViews.Earning::id).toList();
        money.pay(b.owner, b.tenant, b.member, ids);
        assertThatThrownBy(() -> money.pay(b.owner, b.tenant, b.member, ids))
                .isInstanceOf(ConflictException.class);
        assertThat(money.mine(b.employee, b.tenant).paid()).isEqualByComparingTo("150");
        assertThat(money.owed(b.owner, b.tenant).due()).isEmpty();
        assertThat(money.profit(b.owner, b.tenant, null, null).net())
                .isEqualByComparingTo("147.46");
        entityManager.flush();
        var board = dashboard.view(b.owner, b.tenant);
        assertThat(board.money().days()).hasSize(60);
        assertThat(board.money().byPlan())
                .singleElement()
                .satisfies(share -> assertThat(share.name()).isEqualTo("Starter"));
        assertThat(board.leads().added()).isEqualTo(1);
        assertThat(board.leads().stages()).isNotEmpty();
        assertThat(board.recent()).isNotEmpty();
        // An employee without permissions gets no money and nobody else's numbers.
        var own = dashboard.view(b.employee, b.tenant);
        assertThat(own.money()).isNull();
        assertThat(own.leads()).isNull();
        assertThat(own.recent()).isNull();
        // Copying the day repeats the ordinary task only, not the two delivery steps.
        assertThat(taskService.copyPrevious(b.owner, b.tenant, b.member, b.today.plusDays(1)))
                .isEqualTo(1);
    }

    @Test
    void aRejectedPaymentPutsTheLeadBackAndCountsNothing() {
        Business b = business();
        UUID lead = callingLead(b, "9876500011");
        String before = leadService.get(b.owner, b.tenant, lead).status().name();
        leadService.recordPayment(
                b.employee, b.tenant, lead,
                new RecordPaymentRequest(new BigDecimal("500"), null, null, "UPI-TEST"));
        UUID payment = sales.payments(b.owner, b.tenant).waiting().get(0).id();

        sales.reject(b.owner, b.tenant, payment, "Money not received");

        assertThat(leadService.get(b.owner, b.tenant, lead).status().name()).isEqualTo(before);
        assertThat(sales.payments(b.owner, b.tenant).waiting()).isEmpty();
        assertThatThrownBy(() -> sales.confirm(b.owner, b.tenant, payment))
                .isInstanceOf(ConflictException.class);
        assertThat(jobs.jobs(b.owner, b.tenant)).isEmpty();
    }

    @Test
    void onlyTheOwnerWritesThePromptsTheTeamUses() {
        Business b = business();
        prompts.save(b.owner, b.tenant, null, "Text prompt", PromptTemplate.Kind.TEXT,
                "Write an advert in {language}");
        var saved = prompts.list(b.employee, b.tenant);
        assertThat(saved).singleElement()
                .satisfies(prompt -> assertThat(prompt.name()).isEqualTo("Text prompt"));
        UUID id = saved.get(0).id();
        assertThatThrownBy(() -> prompts.delete(b.employee, b.tenant, id))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> prompts.save(
                b.owner, b.tenant, id, " ", PromptTemplate.Kind.TEXT, "x"))
                .isInstanceOf(BadRequestException.class);
        prompts.delete(b.owner, b.tenant, id);
        assertThat(prompts.list(b.owner, b.tenant)).isEmpty();
    }

    @Test
    void workIsGeneratedAndDoneBeforeItIsPaidFor() {
        Business b = business();
        sales.saveService(b.owner, b.tenant, null, service("Make the advert", ServiceType.GENERAL));
        sales.saveService(b.owner, b.tenant, null, new SalesController.ServiceRequest(
                "Run the advert", ServiceType.AD_CAMPAIGN, null, null, false,
                new BigDecimal("400")));
        var services = sales.setup(b.owner, b.tenant).services();
        UUID advert = services.get(0).id();
        UUID campaign = services.get(1).id();
        payPage.savePlan(b.owner, b.tenant, null,
                new PlanRequest("Starter", new BigDecimal("1000"), List.of(), null));
        UUID plan = sales.setup(b.owner, b.tenant).plans().get(0).id();
        sales.saveBreakdown(b.owner, b.tenant, plan, List.of(advert), List.of(
                line("Incentive", "10", false, true)));
        UUID lead = callingLead(b, "9876500014");

        // The advert is in the plan already, so it is neither listed nor charged twice.
        UUID card = work.generate(
                b.employee, b.tenant, lead, plan, List.of(advert, campaign), null,
                "Bakery in Pune");
        var made = work.detail(b.employee, b.tenant, card);
        assertThat(made.agreedAmount()).isEqualByComparingTo("1400");
        assertThat(made.services()).extracting(WorkViews.Service::title)
                .containsExactly("Make the advert", "Run the advert");
        assertThat(made.card().assigneeId()).isEqualTo(b.member);
        assertThat(made.card().paid()).isFalse();
        assertThatThrownBy(() ->
                work.generate(b.employee, b.tenant, lead, plan, List.of(), null, "Bakery"))
                .isInstanceOf(ConflictException.class);

        // Work can be added by phone number, for a client who is not a lead yet.
        var chosen = List.of(advert);
        UUID byHand = work.generateForPhone(
                b.owner, b.tenant, "9876500099", null, chosen, new BigDecimal("500"), "Walk-in");
        assertThat(work.detail(b.owner, b.tenant, byHand).card().phone()).endsWith("9876500099");
        assertThatThrownBy(() -> work.generateForPhone(
                b.owner, b.tenant, "abc", null, chosen, new BigDecimal("500"), "Walk-in"))
                .isInstanceOf(BadRequestException.class);
        work.move(b.owner, b.tenant, byHand, JobStatus.CANCELLED);

        // What the client sent stays with the card, and can be changed there.
        assertThat(made.businessDetails()).isEqualTo("Bakery in Pune");
        assertThatThrownBy(() -> work.saveDetails(b.employee, b.tenant, card, "  "))
                .isInstanceOf(BadRequestException.class);
        work.saveDetails(b.employee, b.tenant, card, "Bakery in Pune, opens at 8");
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
        work.addImage(b.employee, b.tenant, card,
                new MockMultipartFile("file", "../shop.png", "image/png", png));
        var described = work.detail(b.owner, b.tenant, card);
        assertThat(described.businessDetails()).isEqualTo("Bakery in Pune, opens at 8");
        assertThat(described.images()).singleElement().satisfies(name -> {
            assertThat(Path.of("target/test-lead-details", described.card().phone()
                            .replaceAll("[^0-9]", ""), card.toString(), "business-detail-image", name))
                    .hasBinaryContent(png);
            assertThat(work.image(b.owner, b.tenant, card, name).content()).isEqualTo(png);
            work.removeImage(b.owner, b.tenant, card, name);
        });
        assertThat(work.detail(b.owner, b.tenant, card).images()).isEmpty();
        assertThatThrownBy(() -> work.image(b.owner, b.tenant, card, "../../secret.png"))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> work.addImage(b.owner, b.tenant, card,
                new MockMultipartFile("file", "a.png", "image/png", "text".getBytes())))
                .isInstanceOf(BadRequestException.class);

        // The conversation is kept, with one approved answer for each service.
        UUID step = made.services().get(0).id();
        actAs(b.employee);
        aiHistory.add(b.employee, b.tenant, card, step, "chatgpt", "Write it", List.of(), "One", null);
        aiHistory.add(b.employee, b.tenant, card, step, "claude", "Shorter",
                List.of(new AiMessage.Block("details", "Client details", "Bakery", null)), "Two",
                "session-0001");
        aiHistory.add(b.employee, b.tenant, card, made.services().get(1).id(), "claude", "More",
                List.of(), "Three", "session-0002");
        assertThat(aiHistory.sessions(b.employee, b.tenant, card)).singleElement()
                .satisfies(session -> assertThat(session.sessionId()).isEqualTo("session-0002"));
        assertThat(aiHistory.sessions(b.owner, b.tenant, card)).isEmpty();
        // After someone else has said something, the earlier session is out of date.
        actAs(b.owner);
        aiHistory.add(b.owner, b.tenant, card, made.services().get(1).id(), "claude", "Bolder",
                List.of(), "Four", "session-0003");
        assertThat(aiHistory.sessions(b.employee, b.tenant, card)).isEmpty();
        assertThat(aiHistory.sessions(b.owner, b.tenant, card))
                .extracting(AiHistoryService.Session::sessionId)
                .containsExactly("session-0003");
        // The same when one person changes model and then goes back.
        actAs(b.employee);
        aiHistory.add(b.employee, b.tenant, card, made.services().get(1).id(), "chatgpt", "Again",
                List.of(), "Five", null);
        assertThat(aiHistory.sessions(b.employee, b.tenant, card)).isEmpty();
        SecurityContextHolder.clearContext();
        var said = aiHistory.history(b.owner, b.tenant, card).stream()
                .filter(message -> message.stepId().equals(step))
                .toList();
        assertThat(said).extracting(AiHistoryService.View::content)
                .containsExactly("Write it", "One", "Shorter", "Two");
        assertThat(said.get(2).blocks()).extracting(AiMessage.Block::text)
                .containsExactly("Bakery");
        aiHistory.approve(b.employee, b.tenant, card, said.get(1).id());
        entityManager.flush();
        aiHistory.approve(b.employee, b.tenant, card, said.get(3).id());
        entityManager.flush();
        assertThat(aiHistory.history(b.owner, b.tenant, card))
                .filteredOn(AiHistoryService.View::approved)
                .extracting(AiHistoryService.View::content)
                .containsExactly("Two");
        assertThat(aiHistory.progress(b.owner, b.tenant)).singleElement()
                .satisfies(row -> assertThat(row.approvedStepIds()).containsExactly(step));
        work.assign(b.owner, b.tenant, card, null);
        assertThatThrownBy(() -> aiHistory.history(b.employee, b.tenant, card))
                .isInstanceOf(AccessDeniedException.class);
        work.assign(b.owner, b.tenant, card, b.member);

        // Nothing waits for payment, in any order.
        work.setDone(b.employee, b.tenant, card, made.services().get(1).id(), true);
        work.move(b.owner, b.tenant, card, JobStatus.RUNNING);
        assertThat(work.board(b.owner, b.tenant).cards())
                .filteredOn(each -> each.id().equals(card))
                .singleElement()
                .satisfies(row -> {
            assertThat(row.done()).isEqualTo(1);
            assertThat(row.total()).isEqualTo(2);
            assertThat(row.status()).isEqualTo(JobStatus.RUNNING);
        });

        // Sold at a discount.
        work.pay(b.employee, b.tenant, card, new BigDecimal("1200"), "UPI-TEST");
        entityManager.flush();
        var paid = work.detail(b.owner, b.tenant, card);
        assertThat(paid.card().paid()).isTrue();
        assertThat(paid.services()).hasSize(2);
        assertThat(paid.history()).extracting(WorkViews.Event::text).contains(
                "Work generated", "Completed Run the advert",
                "Moved from To do to Running", "Marked as paid: \u20b91200");
        assertThat(money.profit(b.owner, b.tenant, null, null).totals().revenue())
                .isEqualByComparingTo("1200");
        assertThat(incentives.findAllByTenantId(b.tenant)).hasSize(1);
        assertThatThrownBy(() ->
                work.pay(b.employee, b.tenant, card, null, "UPI-TEST"))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void theEmployeeWithTheLeadCanConfirmItsPayment() {
        Business b = business();
        UUID lead = callingLead(b, "9876500012");
        leadService.recordPayment(
                b.employee, b.tenant, lead,
                new RecordPaymentRequest(new BigDecimal("500"), null, null, "UPI-TEST"));
        UUID payment = sales.payments(b.owner, b.tenant).waiting().get(0).id();

        sales.confirm(b.employee, b.tenant, payment);

        assertThat(sales.payments(b.owner, b.tenant).waiting()).isEmpty();
        assertThat(sales.payments(b.owner, b.tenant).decided())
                .singleElement()
                .satisfies(row -> assertThat(row.status()).isEqualTo(PaymentStatus.CONFIRMED));
        // Rejecting stays with the owner.
        assertThatThrownBy(() -> sales.reject(b.employee, b.tenant, payment, null))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void aSampleMadeBeforePaymentCarriesOnIntoTheSale() {
        Business b = business();
        UUID lead = callingLead(b, "9876500013");
        assertThatThrownBy(() -> clientWork.start(b.employee, b.tenant, lead))
                .isInstanceOf(ConflictException.class);
        sales.saveService(b.owner, b.tenant, null, new SalesController.ServiceRequest(
                "Words", ServiceType.TEXT, "Write for {business_details}", null, true));
        sales.saveService(b.owner, b.tenant, null, new SalesController.ServiceRequest(
                "Picture", ServiceType.IMAGE, null, null, true));
        sales.saveService(b.owner, b.tenant, null, service("Clip", ServiceType.VIDEO));
        UUID clip = sales.setup(b.owner, b.tenant).services().stream()
                .filter(each -> !each.beforePayment()).findFirst().orElseThrow().id();
        payPage.savePlan(b.owner, b.tenant, null,
                new PlanRequest("Full", new BigDecimal("2000"), List.of(), null));
        UUID plan = sales.setup(b.owner, b.tenant).plans().get(0).id();
        sales.saveBreakdown(b.owner, b.tenant, plan, List.of(clip), List.of());

        clientWork.start(b.employee, b.tenant, lead);
        clientWork.start(b.employee, b.tenant, lead);
        clientWork.describe(b.employee, b.tenant, lead, "Sweet shop", "Gujarati");
        var steps = clientWork.view(b.employee, b.tenant, lead).steps();
        UUID words = steps.get(0).id();
        UUID picture = steps.get(1).id();
        clientWork.addVersion(b.employee, b.tenant, words, "First draft", null, null);
        clientWork.addVersion(b.employee, b.tenant, words, "Second draft", null, null);
        var second = clientWork.view(b.employee, b.tenant, lead).steps().get(0).versions().get(1);
        clientWork.approve(b.employee, b.tenant, words, second.id());
        assertThatThrownBy(() -> clientWork.done(b.employee, b.tenant, words))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> clientWork.addVersion(
                b.employee, b.tenant, picture, "text", null, null))
                .isInstanceOf(BadRequestException.class);
        clientWork.addVersion(b.employee, b.tenant, picture, null, "Shop/image-v1.png", 100L);
        clientWork.done(b.employee, b.tenant, picture);
        entityManager.flush();

        // Not delivery work until it is paid for.
        assertThat(jobs.jobs(b.owner, b.tenant)).isEmpty();
        assertThat(clientWork.mine(b.employee, b.tenant)).singleElement()
                .satisfies(row -> assertThat(row.done()).isEqualTo(2));
        assertThat(clientWork.view(b.owner, b.tenant, lead).steps().get(0).versions())
                .hasSize(2)
                .last()
                .satisfies(version -> assertThat(version.approved()).isTrue());

        leadService.recordPayment(
                b.employee, b.tenant, lead, new RecordPaymentRequest(null, plan, null, "UPI-TEST"));
        sales.confirm(b.owner, b.tenant, sales.payments(b.owner, b.tenant).waiting().get(0).id());
        entityManager.flush();

        assertThat(jobs.jobs(b.owner, b.tenant)).singleElement().satisfies(job -> {
            assertThat(job.title()).isEqualTo("Full");
            assertThat(job.steps()).extracting(SalesViews.Step::title)
                    .containsExactly("Words", "Picture", "Clip");
            assertThat(job.steps()).extracting(SalesViews.Step::state).containsExactly(
                    SalesViews.StepState.DONE,
                    SalesViews.StepState.DONE,
                    SalesViews.StepState.SELLER);
        });
        // The video is still the seller's to make.
        assertThat(clientWork.mine(b.employee, b.tenant)).singleElement()
                .satisfies(row -> assertThat(row.paid()).isTrue());
        assertThatThrownBy(() -> clientWork.done(b.employee, b.tenant, picture))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void theSellersWorkEndsAtTheCampaignWhichSomeoneElseCanRun() {
        Business b = business();
        UUID lead = callingLead(b, "9876500014");
        sales.saveService(b.owner, b.tenant, null, service("Site", ServiceType.WEBSITE));
        sales.saveService(b.owner, b.tenant, null, service("Ads", ServiceType.AD_CAMPAIGN));
        var services = sales.setup(b.owner, b.tenant).services();
        UUID site = services.stream()
                .filter(each -> each.type() == ServiceType.WEBSITE).findFirst().orElseThrow().id();
        UUID ads = services.stream()
                .filter(each -> each.type() == ServiceType.AD_CAMPAIGN).findFirst().orElseThrow()
                .id();
        payPage.savePlan(b.owner, b.tenant, null,
                new PlanRequest("Reach", new BigDecimal("5000"), List.of(), null));
        UUID plan = sales.setup(b.owner, b.tenant).plans().get(0).id();
        sales.saveBreakdown(b.owner, b.tenant, plan, List.of(site, ads),
                List.of(new SaleTerms.CostLine("Ad budget",
                        SaleTerms.CostKind.AMOUNT, new BigDecimal("1000"),
                        true, false, true)));
        leadService.recordPayment(b.employee, b.tenant, lead,
                new RecordPaymentRequest(null, plan, null, "UPI-9"));
        sales.confirm(b.owner, b.tenant, sales.payments(b.owner, b.tenant).waiting().get(0).id());
        entityManager.flush();

        var job = jobs.jobs(b.owner, b.tenant).get(0);
        UUID siteStep = job.steps().get(0).id();
        UUID adStep = job.steps().get(1).id();
        assertThat(job.steps()).extracting(SalesViews.Step::state).containsExactly(
                SalesViews.StepState.SELLER, SalesViews.StepState.LOCKED);
        AppUser other = saveUser("colleague");
        var invitation = teamService.createInvitation(
                b.owner, b.tenant, other.getEmail(), List.of());
        UUID colleague = teamService.acceptInvitation(
                other.getId(), other.getEmail(), true, invitation.rawToken()).membershipId();
        entityManager.flush();
        entityManager.createNativeQuery(
                        "UPDATE tenant_membership SET onboarding_pending = FALSE WHERE id = :id")
                .setParameter("id", colleague)
                .executeUpdate();
        entityManager.clear();
        assertThatThrownBy(() -> jobs.assign(
                b.owner, b.tenant, siteStep, colleague, LocalDate.now()))
                .isInstanceOf(ConflictException.class);

        clientWork.addVersion(b.employee, b.tenant, siteStep, "https://shop.example", null, null);
        clientWork.done(b.employee, b.tenant, siteStep);
        entityManager.flush();
        assertThat(clientWork.mine(b.employee, b.tenant)).isEmpty();
        jobs.assign(b.owner, b.tenant, adStep, colleague, LocalDate.now().plusDays(1));
        entityManager.flush();

        assertThatThrownBy(() -> campaigns.view(b.employee, b.tenant, adStep))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThat(campaigns.view(other.getId(), b.tenant, adStep).materials())
                .singleElement()
                .satisfies(each -> assertThat(each.content()).isEqualTo("https://shop.example"));
        campaigns.record(other.getId(), b.tenant, adStep, CampaignStatus.RUNNING,
                new BigDecimal("400"), "120 views", null);
        assertThat(campaigns.mine(other.getId(), b.tenant)).singleElement()
                .satisfies(row -> assertThat(row.budget()).isEqualByComparingTo("1000"));
        campaigns.record(other.getId(), b.tenant, adStep, CampaignStatus.COMPLETED,
                new BigDecimal("950"), null, "Client is happy");
        entityManager.flush();

        assertThat(campaigns.mine(other.getId(), b.tenant)).isEmpty();
        assertThat(campaigns.all(b.owner, b.tenant)).singleElement()
                .satisfies(row -> assertThat(row.status()).isEqualTo(CampaignStatus.COMPLETED));
        var finished = jobs.jobs(b.owner, b.tenant).get(0);
        assertThat(finished.done()).isTrue();
        assertThat(finished.costs()).singleElement()
                .satisfies(cost -> assertThat(cost.actual()).isEqualByComparingTo("950"));
    }

    private record Business(
            UUID tenant, UUID owner, UUID employee, UUID member, LocalDate today) {}

    private static SaleTerms.CostLine line(
            String name, String value, boolean visible, boolean incentive) {
        return new SaleTerms.CostLine(
                name,
                incentive ? SaleTerms.CostKind.PERCENT : SaleTerms.CostKind.AMOUNT,
                new BigDecimal(value),
                visible,
                incentive,
                false);
    }

    private static SalesController.ServiceRequest service(String name, ServiceType type) {
        return new SalesController.ServiceRequest(name, type, null, "Instructions", false);
    }

    @Test
    void everyPlanStartsWithTheSampleServices() {
        Business b = business();
        sales.saveService(b.owner, b.tenant, null, new SalesController.ServiceRequest(
                "Picture", ServiceType.IMAGE, "Draw {approved_text}", null, true));
        sales.saveService(b.owner, b.tenant, null, new SalesController.ServiceRequest(
                "Words", ServiceType.TEXT, "Write for {business_details}", null, true));
        sales.saveService(b.owner, b.tenant, null, service("Clip", ServiceType.VIDEO));
        var services = sales.setup(b.owner, b.tenant).services();
        UUID clip = services.stream().filter(s -> !s.beforePayment()).findFirst().orElseThrow().id();
        UUID words = services.stream().filter(s -> s.name().equals("Words")).findFirst()
                .orElseThrow().id();
        payPage.savePlan(b.owner, b.tenant, null,
                new PlanRequest("Full", new BigDecimal("2000"), List.of(), null));
        UUID plan = sales.setup(b.owner, b.tenant).plans().get(0).id();

        assertThatThrownBy(() -> sales.saveBreakdown(
                b.owner, b.tenant, plan, List.of(words), List.of()))
                .isInstanceOf(BadRequestException.class);
        sales.saveBreakdown(b.owner, b.tenant, plan, List.of(clip), List.of());
        leadService.recordPayment(
                b.employee, b.tenant, callingLead(b, "9876500012"),
                new RecordPaymentRequest(null, plan, null, "UPI-TEST"));
        sales.confirm(b.owner, b.tenant,
                sales.payments(b.owner, b.tenant).waiting().get(0).id());
        entityManager.flush();

        assertThat(jobs.jobs(b.owner, b.tenant).get(0).steps())
                .extracting(SalesViews.Step::title)
                .containsExactly("Words", "Picture", "Clip");
    }

    private UUID callingLead(Business b, String number) {
        taskService.create(b.owner, b.tenant, new TaskController.NewTask(
                b.member, b.today, null, WorkKind.LEAD_CALLING, "Calls", null, null, 0, number, null));
        return leadService.today(b.employee, b.tenant).items().get(0).lead().id();
    }

    private Business business() {
        AppUser owner = saveUser("owner");
        AppUser employee = saveUser("employee");
        UUID tenant = tenantService.createTenant(
                owner.getId(), new CreateTenantRequest("Sale Co", BusinessType.OTHER)).tenantId();
        var invitation = teamService.createInvitation(
                owner.getId(), tenant, employee.getEmail(), List.of());
        UUID member = teamService.acceptInvitation(
                employee.getId(), employee.getEmail(), true, invitation.rawToken()).membershipId();
        entityManager.flush();
        entityManager.createNativeQuery(
                        "UPDATE tenant_membership SET onboarding_pending = FALSE WHERE id = :id")
                .setParameter("id", member)
                .executeUpdate();
        entityManager.clear();
        LocalDate today = taskService.forEmployee(owner.getId(), tenant, member, null).today();
        return new Business(tenant, owner.getId(), employee.getId(), member, today);
    }

    private AppUser saveUser(String name) {
        String key = name + "-" + UUID.randomUUID();
        return appUserRepository.saveAndFlush(new AppUser(
                "sub-" + key, key + "@businessos.io", name, AppUserStatus.ACTIVE));
    }

    /** Saved rows record who made them. */
    private static void actAs(UUID userId) {
        AuthenticatedUserPrincipal principal = () -> userId;
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, List.of()));
    }
}
