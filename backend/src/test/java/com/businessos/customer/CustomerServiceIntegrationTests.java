package com.businessos.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.tenant.BusinessType;
import com.businessos.tenant.CreateTenantRequest;
import com.businessos.tenant.Tenant;
import com.businessos.tenant.TenantMembership;
import com.businessos.tenant.TenantMembershipRepository;
import com.businessos.tenant.TenantMembershipStatus;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import com.businessos.tenant.TenantStatus;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import jakarta.persistence.EntityManager;
import jakarta.validation.ConstraintViolationException;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Service and repository integration tests against PostgreSQL 16. Tests roll back cleanly via
 * {@link Transactional} (or explicit cleanup of test-created rows) so pre-existing data stays intact.
 */
@SpringBootTest
@ActiveProfiles("integration")
@EnabledIf("isLocalPostgresAvailable")
class CustomerServiceIntegrationTests {

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private TenantRepository tenantRepository;

    @Autowired
    private TenantMembershipRepository tenantMembershipRepository;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private CustomerService customerService;

    @Autowired
    private CustomerAddressService customerAddressService;

    @Autowired
    private CustomerNoteService customerNoteService;

    @Autowired
    private CustomerTagService customerTagService;

    @Autowired
    private CustomerRepository customerRepository;

    @MockitoSpyBean
    private CustomerAddressRepository customerAddressRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private TransactionTemplate transactionTemplate;

    static boolean isLocalPostgresAvailable() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", 5433), 500);
            return true;
        } catch (IOException ex) {
            return false;
        }
    }

    @Test
    @Transactional
    void customerCrudSearchFilteringAndDuplicateContactSupport() {
        AppUser owner = saveActiveUser("cust-crud");
        UUID tenantId = createTenant(owner, "Salon One", BusinessType.SALON);

        Customer person = customerService.createCustomer(
                owner.getId(),
                tenantId,
                CustomerType.PERSON,
                "Alice Smith",
                " Alice ",
                " Smith ",
                " ALICE@Example.com ",
                " +1-555-0100 ");
        assertThat(person.getStatus()).isEqualTo(CustomerStatus.ACTIVE);
        assertThat(person.getEmail()).isEqualTo("alice@example.com");
        assertThat(person.getPhone()).isEqualTo("+1-555-0100");
        assertThat(person.getFirstName()).isEqualTo("Alice");
        assertThat(person.getLastName()).isEqualTo("Smith");

        // Duplicate email and phone are allowed for another customer in the same tenant
        Customer org = customerService.createCustomer(
                owner.getId(),
                tenantId,
                CustomerType.ORGANIZATION,
                "Family Household Org",
                null,
                null,
                "alice@example.com",
                "+1-555-0100");
        assertThat(org.getId()).isNotEqualTo(person.getId());

        // Update customer & clear optional fields
        Customer updatedOrg = customerService.updateCustomer(
                owner.getId(),
                tenantId,
                org.getId(),
                CustomerType.ORGANIZATION,
                "Acme Catering Co",
                null,
                null,
                "orders@acmecatering.test",
                "  ");
        assertThat(updatedOrg.getDisplayName()).isEqualTo("Acme Catering Co");
        assertThat(updatedOrg.getPhone()).isNull();
        assertThat(updatedOrg.getEmail()).isEqualTo("orders@acmecatering.test");

        // Deactivate and verify status filtering + reactivation
        Customer deactivated = customerService.deactivateCustomer(owner.getId(), tenantId, org.getId());
        assertThat(deactivated.getStatus()).isEqualTo(CustomerStatus.INACTIVE);

        Page<Customer> activeOnly = customerService.listCustomers(
                owner.getId(), tenantId, null, CustomerStatus.ACTIVE, null, PageRequest.of(0, 10));
        assertThat(activeOnly.getContent()).extracting(Customer::getId).containsExactly(person.getId());

        Page<Customer> byTypeOrg = customerService.listCustomers(
                owner.getId(), tenantId, CustomerType.ORGANIZATION, null, "acme", PageRequest.of(0, 10));
        assertThat(byTypeOrg.getContent()).extracting(Customer::getId).containsExactly(org.getId());

        Page<Customer> byPhone = customerService.listCustomers(
                owner.getId(), tenantId, null, null, "0100", PageRequest.of(0, 10));
        assertThat(byPhone.getContent()).extracting(Customer::getId).containsExactly(person.getId());

        Customer reactivated = customerService.reactivateCustomer(owner.getId(), tenantId, org.getId());
        assertThat(reactivated.getStatus()).isEqualTo(CustomerStatus.ACTIVE);

        // Validation rejects invalid email and blank display name
        assertThatThrownBy(() -> customerService.createCustomer(
                owner.getId(), tenantId, CustomerType.PERSON, "   ", null, null, null, null))
                .isInstanceOf(ConstraintViolationException.class);
        assertThatThrownBy(() -> customerService.createCustomer(
                owner.getId(), tenantId, CustomerType.PERSON, "Valid Name", null, null, "bad-email", null))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    @Transactional
    void addressesAllowMultipleNonPrimaryAndSwitchSinglePrimaryAtomically() {
        AppUser owner = saveActiveUser("addr");
        UUID tenantId = createTenant(owner, "Tiffin Express", BusinessType.TIFFIN);
        Customer customer = customerService.createCustomer(
                owner.getId(), tenantId, CustomerType.PERSON, "Rohan", null, null, null, null);

        // Customer can start with non-primary addresses (no primary required)
        CustomerAddress first = customerAddressService.addAddress(
                owner.getId(), tenantId, customer.getId(),
                AddressType.HOME, "Apt", "10 Oak St", null, "Austin", "TX", "78701", "us", false);
        assertThat(first.isPrimary()).isFalse();
        assertThat(first.getCountryCode()).isEqualTo("US");

        CustomerAddress second = customerAddressService.addAddress(
                owner.getId(), tenantId, customer.getId(),
                AddressType.WORK, "Office", "200 Pine Ave", null, "Austin", "TX", "78702", "US", true);
        assertThat(second.isPrimary()).isTrue();

        // Adding another primary demotes the previous primary inside the same transaction
        CustomerAddress third = customerAddressService.addAddress(
                owner.getId(), tenantId, customer.getId(),
                AddressType.BILLING, "HQ", "300 Cedar Blvd", null, "Austin", "TX", "78703", "US", true);
        entityManager.flush();
        entityManager.clear();

        List<CustomerAddress> addresses = customerAddressService.listAddresses(
                owner.getId(), tenantId, customer.getId());
        assertThat(addresses).hasSize(3);
        assertThat(addresses.getFirst().getId()).isEqualTo(third.getId());
        assertThat(addresses.stream().filter(CustomerAddress::isPrimary).toList()).hasSize(1);

        // Change primary explicitly back to first
        customerAddressService.changePrimaryAddress(
                owner.getId(), tenantId, customer.getId(), first.getId());
        entityManager.flush();
        entityManager.clear();

        List<CustomerAddress> afterSwitch = customerAddressService.listAddresses(
                owner.getId(), tenantId, customer.getId());
        assertThat(afterSwitch.stream().filter(CustomerAddress::isPrimary))
                .extracting(CustomerAddress::getId)
                .containsExactly(first.getId());
    }

    @Test
    void primaryAddressSwitchRollsBackIfSaveFails() {
        // Test committed setup -> failed transaction rollback -> isolated cleanup without touching existing rows.
        UUID ownerId = null;
        UUID tenantId = null;
        try {
            record SetupIds(UUID ownerId, UUID tenantId, UUID customerId, UUID firstAddrId, UUID secondAddrId) {}
            SetupIds ids = transactionTemplate.execute(status -> {
                AppUser owner = saveActiveUser("rollback-addr");
                UUID tId = createTenant(owner, "Rollback Addr Tenant", BusinessType.OTHER);
                Customer customer = customerService.createCustomer(
                        owner.getId(), tId, CustomerType.PERSON, "Priya", null, null, null, null);
                CustomerAddress first = customerAddressService.addAddress(
                        owner.getId(), tId, customer.getId(),
                        AddressType.HOME, null, "First Line", null, null, null, null, null, true);
                CustomerAddress second = customerAddressService.addAddress(
                        owner.getId(), tId, customer.getId(),
                        AddressType.WORK, null, "Second Line", null, null, null, null, null, false);
                return new SetupIds(owner.getId(), tId, customer.getId(), first.getId(), second.getId());
            });
            ownerId = ids.ownerId();
            tenantId = ids.tenantId();

            // Simulate failure when saving the new primary after demoting the existing primary
            doThrow(new RuntimeException("Simulated persistence failure"))
                    .when(customerAddressRepository)
                    .saveAndFlush(any(CustomerAddress.class));

            assertThatThrownBy(() -> customerAddressService.changePrimaryAddress(
                    ids.ownerId(), ids.tenantId(), ids.customerId(), ids.secondAddrId()))
                    .isInstanceOf(RuntimeException.class);

            // Original primary remains isPrimary=true after transaction rollback
            List<CustomerAddress> reloaded = customerAddressService.listAddresses(
                    ids.ownerId(), ids.tenantId(), ids.customerId());
            assertThat(reloaded.stream().filter(CustomerAddress::isPrimary))
                    .extracting(CustomerAddress::getId)
                    .containsExactly(ids.firstAddrId());
        } finally {
            if (tenantId != null && ownerId != null) {
                UUID cleanupTenantId = tenantId;
                UUID cleanupOwnerId = ownerId;
                transactionTemplate.executeWithoutResult(status -> {
                    entityManager.createNativeQuery(
                                    "DELETE FROM customer_address WHERE tenant_id = :tenantId")
                            .setParameter("tenantId", cleanupTenantId)
                            .executeUpdate();
                    entityManager.createNativeQuery(
                                    "DELETE FROM customer WHERE tenant_id = :tenantId")
                            .setParameter("tenantId", cleanupTenantId)
                            .executeUpdate();
                    entityManager.createNativeQuery(
                                    "DELETE FROM tenant_configuration WHERE tenant_id = :tenantId")
                            .setParameter("tenantId", cleanupTenantId)
                            .executeUpdate();
                    entityManager.createNativeQuery(
                                    "DELETE FROM tenant_membership WHERE tenant_id = :tenantId")
                            .setParameter("tenantId", cleanupTenantId)
                            .executeUpdate();
                    entityManager.createNativeQuery(
                                    "DELETE FROM tenant WHERE id = :tenantId")
                            .setParameter("tenantId", cleanupTenantId)
                            .executeUpdate();
                    entityManager.createNativeQuery(
                                    "DELETE FROM app_user WHERE id = :userId")
                            .setParameter("userId", cleanupOwnerId)
                            .executeUpdate();
                });
            }
        }
    }

    @Test
    @Transactional
    void rolePermissionsCoverAllFourRolesAcrossCustomerNotesAndTags() {
        AppUser owner = saveActiveUser("rbac-owner");
        AppUser admin = saveActiveUser("rbac-admin");
        AppUser manager = saveActiveUser("rbac-manager");
        AppUser staff = saveActiveUser("rbac-staff");

        UUID tenantId = createTenant(owner, "RBAC Studio", BusinessType.SALON);
        Tenant tenant = tenantRepository.findById(tenantId).orElseThrow();
        tenantMembershipRepository.saveAllAndFlush(List.of(
                new TenantMembership(tenant, admin, TenantRole.ADMIN, TenantMembershipStatus.ACTIVE),
                new TenantMembership(tenant, manager, TenantRole.MANAGER, TenantMembershipStatus.ACTIVE),
                new TenantMembership(tenant, staff, TenantRole.STAFF, TenantMembershipStatus.ACTIVE)));

        // STAFF can create & edit customer, create & edit notes, list tags, and assign/remove tags
        Customer customer = customerService.createCustomer(
                staff.getId(), tenantId, CustomerType.PERSON, "Walk-In", null, null, null, null);
        CustomerNote note = customerNoteService.createNote(
                staff.getId(), tenantId, customer.getId(), "Initial note");
        CustomerNote edited = customerNoteService.editNote(
                staff.getId(), tenantId, customer.getId(), note.getId(), "Updated note");
        assertThat(edited.getContent()).isEqualTo("Updated note");

        // STAFF cannot deactivate/reactivate customer, delete notes, or manage tag definitions
        assertThatThrownBy(() -> customerService.deactivateCustomer(staff.getId(), tenantId, customer.getId()))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> customerNoteService.deleteNote(
                staff.getId(), tenantId, customer.getId(), note.getId()))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> customerTagService.createTag(staff.getId(), tenantId, "VIP", "#112233"))
                .isInstanceOf(AccessDeniedException.class);

        // OWNER, ADMIN, and MANAGER can create/update/delete tags and delete notes
        CustomerTag vipTag = customerTagService.createTag(manager.getId(), tenantId, "  VIP  ", "#112233");
        assertThat(vipTag.getName()).isEqualTo("VIP");
        assertThatThrownBy(() -> customerTagService.createTag(admin.getId(), tenantId, "vip", null))
                .isInstanceOf(ConflictException.class);

        assertThatThrownBy(() -> customerTagService.updateTag(
                staff.getId(), tenantId, vipTag.getId(), "VIP+", null))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> customerTagService.deleteTag(
                staff.getId(), tenantId, vipTag.getId()))
                .isInstanceOf(AccessDeniedException.class);

        // STAFF can assign and remove tags cleanly; duplicate assignment fails with 409 ConflictException
        customerTagService.assignTagToCustomer(staff.getId(), tenantId, customer.getId(), vipTag.getId());
        assertThat(customerTagService.listCustomerTags(staff.getId(), tenantId, customer.getId()))
                .extracting(CustomerTag::getName)
                .containsExactly("VIP");

        assertThatThrownBy(() -> customerTagService.assignTagToCustomer(
                admin.getId(), tenantId, customer.getId(), vipTag.getId()))
                .isInstanceOf(ConflictException.class);

        customerTagService.removeTagFromCustomer(staff.getId(), tenantId, customer.getId(), vipTag.getId());
        assertThat(customerTagService.listCustomerTags(owner.getId(), tenantId, customer.getId())).isEmpty();

        // MANAGER can delete note and deactivate/reactivate customer
        customerNoteService.deleteNote(manager.getId(), tenantId, customer.getId(), note.getId());
        assertThat(customerNoteService.listNotes(owner.getId(), tenantId, customer.getId())).isEmpty();

        customerService.deactivateCustomer(manager.getId(), tenantId, customer.getId());
        customerService.reactivateCustomer(admin.getId(), tenantId, customer.getId());

        // Assign tag again then deleteTag deletes mappings + tag cleanly
        customerTagService.assignTagToCustomer(owner.getId(), tenantId, customer.getId(), vipTag.getId());
        customerTagService.deleteTag(owner.getId(), tenantId, vipTag.getId());
        assertThat(customerTagService.listTags(owner.getId(), tenantId)).isEmpty();
        assertThat(customerTagService.listCustomerTags(owner.getId(), tenantId, customer.getId())).isEmpty();
    }

    @Test
    @Transactional
    void enforcesCrossTenantIsolationAndReturnsNotFoundWithoutLeakingForeignRecords() {
        AppUser ownerA = saveActiveUser("iso-a");
        AppUser ownerB = saveActiveUser("iso-b");
        AppUser nonMember = saveActiveUser("iso-none");
        AppUser suspended = saveActiveUser("iso-susp");
        AppUser inactiveUser = appUserRepository.saveAndFlush(new AppUser(
                "sub-inact-" + UUID.randomUUID(), "inact@test.io", "Inactive", AppUserStatus.INACTIVE));

        UUID tenantA = createTenant(ownerA, "Tenant A", BusinessType.SALON);
        UUID tenantB = createTenant(ownerB, "Tenant B", BusinessType.TIFFIN);
        Tenant inactiveTenant = tenantRepository.saveAndFlush(
                new Tenant("Inactive Tenant", BusinessType.OTHER, TenantStatus.INACTIVE));

        Tenant tenantAEntity = tenantRepository.findById(tenantA).orElseThrow();
        tenantMembershipRepository.saveAllAndFlush(List.of(
                new TenantMembership(tenantAEntity, suspended, TenantRole.OWNER, TenantMembershipStatus.SUSPENDED),
                new TenantMembership(inactiveTenant, ownerA, TenantRole.OWNER, TenantMembershipStatus.ACTIVE)));

        Customer customerB = customerService.createCustomer(
                ownerB.getId(), tenantB, CustomerType.ORGANIZATION, "Secret B", null, null, null, null);
        CustomerAddress addressB = customerAddressService.addAddress(
                ownerB.getId(), tenantB, customerB.getId(),
                AddressType.BILLING, null, "99 Hidden Rd", null, null, null, null, null, true);
        CustomerNote noteB = customerNoteService.createNote(
                ownerB.getId(), tenantB, customerB.getId(), "Confidential B");
        CustomerTag tagB = customerTagService.createTag(ownerB.getId(), tenantB, "TagB", null);
        Customer customerA = customerService.createCustomer(
                ownerA.getId(), tenantA, CustomerType.PERSON, "Public A", null, null, null, null);

        // Non-member, suspended member, inactive user -> AccessDeniedException
        assertThatThrownBy(() -> customerService.getCustomer(nonMember.getId(), tenantA, customerA.getId()))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> customerService.getCustomer(suspended.getId(), tenantA, customerA.getId()))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> customerService.getCustomer(inactiveUser.getId(), tenantA, customerA.getId()))
                .isInstanceOf(AccessDeniedException.class);

        // Inactive tenant -> 404 ResourceNotFoundException
        assertThatThrownBy(() -> customerService.listCustomers(
                ownerA.getId(), inactiveTenant.getId(), null, null, null, PageRequest.of(0, 10)))
                .isInstanceOf(ResourceNotFoundException.class);

        // Owner A accessing Tenant B resources using Tenant A scope -> 404 ResourceNotFoundException
        assertThatThrownBy(() -> customerService.getCustomer(ownerA.getId(), tenantA, customerB.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> customerAddressService.changePrimaryAddress(
                ownerA.getId(), tenantA, customerB.getId(), addressB.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> customerNoteService.editNote(
                ownerA.getId(), tenantA, customerB.getId(), noteB.getId(), "Tamper"))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> customerTagService.assignTagToCustomer(
                ownerA.getId(), tenantA, customerA.getId(), tagB.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> customerTagService.deleteTag(ownerA.getId(), tenantA, tagB.getId()))
                .isInstanceOf(ResourceNotFoundException.class);

        // Tenant A repository list never includes Tenant B customers
        assertThat(customerRepository.findByIdAndTenantId(customerB.getId(), tenantA)).isEmpty();
    }

    @Test
    void concurrentDuplicateTagCreationTranslatesToConflict() throws Exception {
        UUID ownerId = null;
        UUID tenantId = null;
        try {
            var setup = transactionTemplate.execute(status -> {
                AppUser owner = saveActiveUser("conc-tag-owner");
                UUID tid = createTenant(owner, "Concurrent Tag Biz", BusinessType.OTHER);
                return new Object[] { owner.getId(), tid };
            });
            ownerId = (UUID) setup[0];
            tenantId = (UUID) setup[1];
            UUID finalOwnerId = ownerId;
            UUID finalTenantId = tenantId;

            List<Throwable> outcomes = runConcurrently(
                    () -> {
                        customerTagService.createTag(finalOwnerId, finalTenantId, "VIP", "#111111");
                        return null;
                    },
                    () -> {
                        customerTagService.createTag(finalOwnerId, finalTenantId, "vip", "#222222");
                        return null;
                    });

            long successes = outcomes.stream().filter(t -> t == null).count();
            List<Throwable> errors = outcomes.stream().filter(t -> t != null).toList();
            assertThat(successes).isEqualTo(1);
            assertThat(errors).hasSize(1);
            assertThat(errors.get(0)).isInstanceOf(ConflictException.class);

            List<CustomerTag> tags = customerTagService.listTags(ownerId, tenantId);
            assertThat(tags).hasSize(1);
        } finally {
            cleanupTenantAndOwner(tenantId, ownerId);
        }
    }

    @Test
    void concurrentDuplicateTagAssignmentTranslatesToConflict() throws Exception {
        UUID ownerId = null;
        UUID tenantId = null;
        try {
            var setup = transactionTemplate.execute(status -> {
                AppUser owner = saveActiveUser("conc-assign-owner");
                UUID tid = createTenant(owner, "Concurrent Assign Biz", BusinessType.OTHER);
                Customer customer = customerService.createCustomer(
                        owner.getId(), tid, CustomerType.PERSON, "Tagged Customer", null, null, null, null);
                CustomerTag tag = customerTagService.createTag(owner.getId(), tid, "Priority", "#abcdef");
                return new Object[] { owner.getId(), tid, customer.getId(), tag.getId() };
            });
            ownerId = (UUID) setup[0];
            tenantId = (UUID) setup[1];
            UUID customerId = (UUID) setup[2];
            UUID tagId = (UUID) setup[3];

            UUID finalOwnerId = ownerId;
            UUID finalTenantId = tenantId;
            List<Throwable> outcomes = runConcurrently(
                    () -> {
                        customerTagService.assignTagToCustomer(finalOwnerId, finalTenantId, customerId, tagId);
                        return null;
                    },
                    () -> {
                        customerTagService.assignTagToCustomer(finalOwnerId, finalTenantId, customerId, tagId);
                        return null;
                    });

            long successes = outcomes.stream().filter(t -> t == null).count();
            List<Throwable> errors = outcomes.stream().filter(t -> t != null).toList();
            assertThat(successes).isEqualTo(1);
            assertThat(errors).hasSize(1);
            assertThat(errors.get(0)).isInstanceOf(ConflictException.class);

            List<CustomerTag> assignedTags = customerTagService.listCustomerTags(ownerId, tenantId, customerId);
            assertThat(assignedTags).hasSize(1);
        } finally {
            cleanupTenantAndOwner(tenantId, ownerId);
        }
    }

    @Test
    void concurrentPrimaryAddressChangesLeaveSinglePrimaryWithoutUniqueViolation() throws Exception {
        UUID ownerId = null;
        UUID tenantId = null;
        try {
            var setup = transactionTemplate.execute(status -> {
                AppUser owner = saveActiveUser("conc-addr-owner");
                UUID tid = createTenant(owner, "Concurrent Addr Biz", BusinessType.OTHER);
                Customer customer = customerService.createCustomer(
                        owner.getId(), tid, CustomerType.PERSON, "Address Customer", null, null, null, null);
                CustomerAddress a1 = customerAddressService.addAddress(
                        owner.getId(), tid, customer.getId(), AddressType.HOME,
                        "Home", "1 First St", null, "Mumbai", "MH", "400001", "IN", true);
                CustomerAddress a2 = customerAddressService.addAddress(
                        owner.getId(), tid, customer.getId(), AddressType.WORK,
                        "Work", "2 Second St", null, "Mumbai", "MH", "400002", "IN", false);
                CustomerAddress a3 = customerAddressService.addAddress(
                        owner.getId(), tid, customer.getId(), AddressType.BILLING,
                        "Billing", "3 Third St", null, "Mumbai", "MH", "400003", "IN", false);
                return new Object[] { owner.getId(), tid, customer.getId(), a2.getId(), a3.getId() };
            });
            ownerId = (UUID) setup[0];
            tenantId = (UUID) setup[1];
            UUID customerId = (UUID) setup[2];
            UUID addr2Id = (UUID) setup[3];
            UUID addr3Id = (UUID) setup[4];

            UUID finalOwnerId = ownerId;
            UUID finalTenantId = tenantId;
            List<Throwable> outcomes = runConcurrently(
                    () -> {
                        customerAddressService.changePrimaryAddress(finalOwnerId, finalTenantId, customerId, addr2Id);
                        return null;
                    },
                    () -> {
                        customerAddressService.changePrimaryAddress(finalOwnerId, finalTenantId, customerId, addr3Id);
                        return null;
                    });

            assertThat(outcomes).containsExactly(null, null);

            List<CustomerAddress> addresses = customerAddressService.listAddresses(ownerId, tenantId, customerId);
            List<CustomerAddress> primaries = addresses.stream().filter(CustomerAddress::isPrimary).toList();
            assertThat(primaries).hasSize(1);
            assertThat(primaries.get(0).getId()).isIn(addr2Id, addr3Id);
        } finally {
            cleanupTenantAndOwner(tenantId, ownerId);
        }
    }

    private List<Throwable> runConcurrently(Callable<Void> taskA, Callable<Void> taskB) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Callable<Throwable> wrapA = () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                try {
                    taskA.call();
                    return null;
                } catch (Throwable ex) {
                    return ex;
                }
            };
            Callable<Throwable> wrapB = () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                try {
                    taskB.call();
                    return null;
                } catch (Throwable ex) {
                    return ex;
                }
            };
            Future<Throwable> fA = pool.submit(wrapA);
            Future<Throwable> fB = pool.submit(wrapB);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<Throwable> results = new ArrayList<>();
            results.add(fA.get(15, TimeUnit.SECONDS));
            results.add(fB.get(15, TimeUnit.SECONDS));
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private void cleanupTenantAndOwner(UUID tenantId, UUID ownerId) {
        if (tenantId == null && ownerId == null) {
            return;
        }
        transactionTemplate.executeWithoutResult(status -> {
            if (tenantId != null) {
                entityManager.createNativeQuery("DELETE FROM customer_tag_mapping WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery("DELETE FROM customer_tag WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery("DELETE FROM customer_note WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery("DELETE FROM customer_address WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery("DELETE FROM customer WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery("DELETE FROM tenant_configuration WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery("DELETE FROM tenant_profile WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery("DELETE FROM tenant_membership WHERE tenant_id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
                entityManager.createNativeQuery("DELETE FROM tenant WHERE id = :tenantId")
                        .setParameter("tenantId", tenantId)
                        .executeUpdate();
            }
            if (ownerId != null) {
                entityManager.createNativeQuery("DELETE FROM app_user WHERE id = :userId")
                        .setParameter("userId", ownerId)
                        .executeUpdate();
            }
        });
    }

    private AppUser saveActiveUser(String prefix) {
        return appUserRepository.saveAndFlush(new AppUser(
                "sub-" + prefix + "-" + UUID.randomUUID(),
                prefix + "-" + UUID.randomUUID() + "@businessos.io",
                prefix,
                AppUserStatus.ACTIVE));
    }

    private UUID createTenant(AppUser owner, String name, BusinessType type) {
        return tenantService.createTenant(owner.getId(), new CreateTenantRequest(name, type))
                .tenantId();
    }
}
