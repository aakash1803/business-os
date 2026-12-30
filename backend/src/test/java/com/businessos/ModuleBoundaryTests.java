package com.businessos;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * A package's repositories are its tables. Other packages should go through its services or listen
 * to its events. The list below is what already breaks that rule: it may only get shorter.
 */
class ModuleBoundaryTests {

    private static final Path SOURCES = Path.of("src", "main", "java", "com", "businessos");

    private static final Pattern FOREIGN =
            Pattern.compile("import com\\.businessos\\.(\\w+)\\.(\\w+Repository);");

    private static final Set<String> KNOWN = Set.of(
            "attendance -> tenant.TenantMembershipRepository",
            "catalogue -> tenant.TenantRepository",
            "config -> user.AppUserRepository",
            "customer -> lead.LeadRepository",
            "customer -> tenant.TenantMembershipRepository",
            "customer -> tenant.TenantProfileRepository",
            "dashboard -> lead.LeadPaymentRepository",
            "dashboard -> lead.LeadRepository",
            "lead -> attendance.AttendanceRepository",
            "lead -> customer.CustomerRepository",
            "lead -> tenant.TenantMembershipRepository",
            "lead -> tenant.TenantRepository",
            "operating -> tenant.TenantConfigurationRepository",
            "operating -> tenant.TenantRepository",
            "order -> catalogue.CatalogueItemRepository",
            "order -> customer.CustomerRepository",
            "order -> tenant.TenantRepository",
            "paypage -> tenant.TenantMembershipRepository",
            "paypage -> tenant.TenantRepository",
            "sales -> lead.LeadPaymentRepository",
            "sales -> lead.LeadRepository",
            "sales -> paypage.BillingPlanRepository",
            "sales -> tenant.TenantMembershipRepository",
            "sales -> tenant.TenantRepository",
            "task -> tenant.TenantMembershipRepository",
            "task -> tenant.TenantRepository",
            "tenant -> user.AppUserRepository");

    @Test
    void noPackageNewlyReachesIntoAnotherPackagesTables() throws IOException {
        Set<String> found = new TreeSet<>();
        try (Stream<Path> files = Files.walk(SOURCES)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                String module = SOURCES.relativize(file).getName(0).toString();
                var matcher = FOREIGN.matcher(Files.readString(file));
                while (matcher.find()) {
                    if (!matcher.group(1).equals(module)) {
                        found.add(module + " -> " + matcher.group(1) + "." + matcher.group(2));
                    }
                }
            }
        }
        assertThat(found).containsExactlyInAnyOrderElementsOf(KNOWN);
    }
}
