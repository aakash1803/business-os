package com.businessos.customer;

import static org.assertj.core.api.Assertions.assertThat;

import com.businessos.tenant.BusinessType;
import com.businessos.tenant.Tenant;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantStatus;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.UUID;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/**
 * Validates M7 customer JPA mappings against PostgreSQL 16 ({@code ddl-auto=validate})
 * inside auto-rolled-back transactions so existing database rows remain untouched.
 */
@SpringBootTest
@ActiveProfiles("integration")
@EnabledIf("isLocalPostgresAvailable")
class CustomerSchemaValidationTests {

    @Autowired
    private TenantRepository tenantRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private CustomerAddressRepository customerAddressRepository;

    @Autowired
    private CustomerNoteRepository customerNoteRepository;

    @Autowired
    private CustomerTagRepository customerTagRepository;

    @Autowired
    private CustomerTagMappingRepository customerTagMappingRepository;

    @Autowired
    private EntityManager entityManager;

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
    void repositoriesPersistAndLoadLazyAssociationsWithinRolledBackTransaction() {
        Tenant tenant = tenantRepository.saveAndFlush(
                new Tenant("Customer Schema Test Tenant", BusinessType.SALON, TenantStatus.ACTIVE));
        UUID tenantId = tenant.getId();

        Customer customer = new Customer(
                tenantId, CustomerType.PERSON, "Jane Doe", CustomerStatus.ACTIVE);
        customer.setFirstName("Jane");
        customer.setLastName("Doe");
        customer.setEmail("jane@example.com");
        customer.setPhone("+1-555-0101");
        Customer savedCustomer = customerRepository.saveAndFlush(customer);

        assertThat(savedCustomer.getId()).isNotNull();
        assertThat(savedCustomer.getTenantId()).isEqualTo(tenantId);
        assertThat(savedCustomer.getCreatedAt()).isNotNull();
        assertThat(savedCustomer.getCreatedBy()).isNotNull();
        assertThat(savedCustomer.getUpdatedAt()).isNotNull();
        assertThat(savedCustomer.getUpdatedBy()).isNotNull();

        CustomerAddress address = new CustomerAddress(
                savedCustomer, AddressType.HOME, "100 Main St", true);
        address.setLabel("Home");
        address.setCity("Austin");
        address.setCountryCode("US");
        CustomerAddress savedAddress = customerAddressRepository.saveAndFlush(address);

        CustomerNote note = new CustomerNote(savedCustomer, "Prefers morning appointments");
        CustomerNote savedNote = customerNoteRepository.saveAndFlush(note);

        CustomerTag tag = customerTagRepository.saveAndFlush(
                new CustomerTag(tenantId, "VIP", "#111827"));

        CustomerTagMapping mapping = customerTagMappingRepository.saveAndFlush(
                new CustomerTagMapping(savedCustomer, tag));

        entityManager.flush();
        entityManager.clear();

        CustomerAddress reloadedAddress =
                customerAddressRepository.findById(savedAddress.getId()).orElseThrow();
        assertThat(reloadedAddress.getTenantId()).isEqualTo(tenantId);
        assertThat(reloadedAddress.getCustomerId()).isEqualTo(savedCustomer.getId());
        assertThat(Hibernate.isInitialized(reloadedAddress.getCustomer())).isFalse();
        assertThat(reloadedAddress.getCustomer().getDisplayName()).isEqualTo("Jane Doe");

        entityManager.clear();
        CustomerNote reloadedNote =
                customerNoteRepository.findById(savedNote.getId()).orElseThrow();
        assertThat(Hibernate.isInitialized(reloadedNote.getCustomer())).isFalse();
        assertThat(reloadedNote.getContent()).isEqualTo("Prefers morning appointments");

        entityManager.clear();
        CustomerTagMapping reloadedMapping =
                customerTagMappingRepository.findById(mapping.getId()).orElseThrow();
        assertThat(Hibernate.isInitialized(reloadedMapping.getCustomer())).isFalse();
        assertThat(Hibernate.isInitialized(reloadedMapping.getTag())).isFalse();
        assertThat(reloadedMapping.getTag().getName()).isEqualTo("VIP");
    }
}
