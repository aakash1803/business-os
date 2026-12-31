package com.businessos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessos.dashboard.DashboardService;
import com.businessos.lead.LeadProgressService;
import com.businessos.lead.LeadService;
import com.businessos.sales.JobService;
import com.businessos.sales.MoneyService;
import com.businessos.sales.SalesService;
import com.businessos.task.TaskService;
import com.businessos.task.WorkKind;
import com.businessos.tenant.TenantService;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** Keeps the demo script in step with the schema, and readable by the application. Rolls back. */
@SpringBootTest
@ActiveProfiles("integration")
@Transactional
class DemoDataIntegrationTests {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AppUserRepository users;
    @Autowired private TenantService tenants;
    @Autowired private TaskService tasks;
    @Autowired private LeadService leads;
    @Autowired private LeadProgressService progress;
    @Autowired private SalesService sales;
    @Autowired private JobService jobs;
    @Autowired private MoneyService money;
    @Autowired private DashboardService dashboard;
    @Autowired private com.businessos.sales.ClientWorkService clientWork;
    @Autowired private com.businessos.sales.CampaignService campaigns;

    @Test
    void theScriptRefusesUnlessToldItIsLocal() throws IOException {
        String script = Files.readString(Path.of("demo", "demo-data.sql"));
        assertThatThrownBy(() -> jdbc.execute(script)).hasMessageContaining("local database only");
    }

    @Test
    void theDemoBusinessHasTheAskedForStaffAndTasks() throws IOException {
        String key = "owner-" + UUID.randomUUID();
        UUID owner = users.saveAndFlush(new AppUser(
                "sub-" + key, key + "@businessos.io", "Owner", AppUserStatus.ACTIVE)).getId();
        jdbc.execute("SET LOCAL demo.environment = 'local'");
        jdbc.execute("SET LOCAL demo.owner_email = '" + key + "@businessos.io'");
        // Put together as generate-demo-data.ps1 does it.
        String script = Files.readString(Path.of("demo", "demo-data.sql"))
                .replace("-- @clean-data", Files.readString(Path.of("demo", "clean-data.sql")));
        jdbc.execute(script);
        // A second run replaces the first.
        jdbc.execute(script);

        var workspaces = tenants.listWorkspaces(owner).workspaces();
        assertThat(workspaces).hasSize(1);
        UUID tenant = workspaces.get(0).tenantId();

        var staff = tasks.employees(owner, tenant);
        assertThat(staff).hasSize(12);
        int callers = 0;
        for (var person : staff) {
            var day = tasks.forEmployee(owner, tenant, person.membershipId(), null).tasks();
            assertThat(day.size()).as(person.name()).isBetween(6, 12);
            var calling = day.stream().filter(task -> task.kind() == WorkKind.LEAD_CALLING).toList();
            if (!calling.isEmpty()) {
                callers++;
                assertThat(calling.get(0).total()).isPositive();
            }
        }
        assertThat(callers).isEqualTo(8);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM membership_role m JOIN tenant_role r ON r.id = m.role_id"
                        + " WHERE r.name = 'Manager'", Integer.class)).isEqualTo(2);

        // Team progress shows each person's whole day, not only the calling.
        assertThat(tasks.team(owner, tenant, null))
                .hasSize(12)
                .allSatisfy(person -> assertThat(person.tasks()).hasSizeBetween(6, 12));

        // Every screen can read what the script wrote.
        assertThat(sales.payments(owner, tenant).waiting()).hasSize(3);
        assertThat(sales.setup(owner, tenant).services()).hasSize(6);
        assertThat(sales.setup(owner, tenant).plans()).hasSize(4);
        assertThat(sales.onSale(owner, tenant)).hasSize(4);
        assertThat(jobs.jobs(owner, tenant)).hasSize(8);
        assertThat(money.owed(owner, tenant).approvals()).isNotEmpty();
        assertThat(money.owed(owner, tenant).due()).isNotEmpty();
        assertThat(money.profit(owner, tenant, null, null).net()).isPositive();
        assertThat(progress.team(owner, tenant, null).employees()).hasSize(12);
        var board = dashboard.view(owner, tenant);
        assertThat(board.calls().size()).isGreaterThan(60);
        assertThat(board.money().byPlan()).hasSize(4);
        assertThat(board.recent()).isNotEmpty();
        UUID ravi = jdbc.queryForObject(
                "SELECT user_id FROM tenant_membership m JOIN app_user u ON u.id = m.user_id"
                        + " WHERE u.cognito_sub = 'demo-3'", UUID.class);
        assertThat(leads.today(ravi, tenant).items()).isNotEmpty();
        var sample = clientWork.mine(ravi, tenant).stream()
                .filter(row -> !row.paid())
                .findFirst()
                .orElseThrow();
        assertThat(clientWork.view(ravi, tenant, sample.leadId()).steps()).hasSize(2);

        // One campaign at every stage, from waiting to be given out to completed.
        assertThat(campaigns.all(owner, tenant))
                .extracting(row -> row.status() == null
                        ? (row.assignee() == null ? "QUEUE" : "GIVEN")
                        : row.status().name())
                .containsExactlyInAnyOrder(
                        "RUNNING", "COMPLETED", "PAUSED", "GIVEN", "QUEUE", "QUEUE");
        var work = jobs.jobs(owner, tenant);
        assertThat(work).filteredOn(job -> job.done()).isNotEmpty();
        assertThat(work.stream().flatMap(job -> job.steps().stream()))
                .extracting(step -> step.state().name())
                .contains("SELLER", "WAITING", "ASSIGNED", "DONE", "LOCKED");
        var running = campaigns.all(owner, tenant).stream()
                .filter(row -> row.status() != null && row.status().name().equals("COMPLETED"))
                .findFirst()
                .orElseThrow();
        var campaign = campaigns.view(owner, tenant, running.stepId());
        assertThat(campaign.entries()).hasSize(2);
        assertThat(campaign.materials()).hasSizeGreaterThanOrEqualTo(3);
    }
}
