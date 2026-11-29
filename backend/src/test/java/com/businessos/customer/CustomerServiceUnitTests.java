package com.businessos.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.businessos.common.ConflictException;
import com.businessos.common.GlobalExceptionHandler;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.test.util.ReflectionTestUtils;

class CustomerServiceUnitTests {

    @Test
    void createTagTranslatesConcurrentDataIntegrityViolationToConflictException() {
        TenantService tenantService = mock(TenantService.class);
        CustomerService customerService = mock(CustomerService.class);
        CustomerTagRepository tagRepository = mock(CustomerTagRepository.class);
        CustomerTagMappingRepository mappingRepository = mock(CustomerTagMappingRepository.class);

        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        when(tagRepository.findByTenantIdAndNameIgnoreCase(tenantId, "VIP"))
                .thenReturn(Optional.empty());
        when(tagRepository.saveAndFlush(any(CustomerTag.class)))
                .thenThrow(new DataIntegrityViolationException("uk_customer_tag_tenant_lower_name"));

        CustomerTagService tagService = new CustomerTagService(
                tenantService, customerService, tagRepository, mappingRepository);

        assertThatThrownBy(() -> tagService.createTag(userId, tenantId, "  VIP  ", "#ff00aa"))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already exists");
    }

    @Test
    void assignTagTranslatesConcurrentDuplicateMappingToConflictException() {
        TenantService tenantService = mock(TenantService.class);
        CustomerService customerService = mock(CustomerService.class);
        CustomerTagRepository tagRepository = mock(CustomerTagRepository.class);
        CustomerTagMappingRepository mappingRepository = mock(CustomerTagMappingRepository.class);

        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID tagId = UUID.randomUUID();

        Customer customer = new Customer(tenantId, CustomerType.PERSON, "Alice", CustomerStatus.ACTIVE);
        ReflectionTestUtils.setField(customer, "id", customerId);
        CustomerTag tag = new CustomerTag(tenantId, "VIP", null);
        ReflectionTestUtils.setField(tag, "id", tagId);

        when(customerService.requireCustomerInTenant(tenantId, customerId)).thenReturn(customer);
        when(tagRepository.findByIdAndTenantId(tagId, tenantId)).thenReturn(Optional.of(tag));
        when(mappingRepository.existsByTenantIdAndCustomerIdAndTagId(tenantId, customerId, tagId))
                .thenReturn(false);
        when(mappingRepository.saveAndFlush(any(CustomerTagMapping.class)))
                .thenThrow(new DataIntegrityViolationException("uk_customer_tag_mapping_tenant_customer_tag"));

        CustomerTagService tagService = new CustomerTagService(
                tenantService, customerService, tagRepository, mappingRepository);

        assertThatThrownBy(() -> tagService.assignTagToCustomer(userId, tenantId, customerId, tagId))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already assigned");
    }

    @Test
    void globalExceptionHandlerMapsConflictAndBadRequestExceptions() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();

        ProblemDetail conflict = handler.handleConflict(new ConflictException("Duplicate tag"));
        assertThat(conflict.getStatus()).isEqualTo(HttpStatus.CONFLICT.value());
        assertThat(conflict.getDetail()).isEqualTo("Duplicate tag");

        ProblemDetail invalid = handler.handleIllegalArgument(new IllegalArgumentException("Invalid color"));
        assertThat(invalid.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        assertThat(invalid.getDetail()).isEqualTo("Invalid color");

        assertThat(TenantRole.STAFF).isNotNull();
    }
}
