package com.businessos.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.GlobalExceptionHandler;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import jakarta.servlet.ServletException;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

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
    void globalExceptionHandlerMapsExpectedValidationTo400AndLeavesIllegalArgumentUnhandled()
            throws Exception {
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new TestThrowingController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        // Domain validation failures -> HTTP 400
        mockMvc.perform(get("/test-errors/bad-request"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Invalid customer email"));

        // Conflicts -> HTTP 409
        mockMvc.perform(get("/test-errors/conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Duplicate tag"));

        // Unexpected IllegalArgumentException -> NOT swallowed as 400; remains server failure
        assertThatThrownBy(() -> mockMvc.perform(get("/test-errors/illegal-argument")))
                .isInstanceOf(ServletException.class)
                .hasCauseInstanceOf(IllegalArgumentException.class)
                .cause()
                .hasMessage("Internal invariant violation");

        assertThat(TenantRole.STAFF).isNotNull();
    }

    @RestController
    private static class TestThrowingController {

        @GetMapping("/test-errors/bad-request")
        void throwBadRequest() {
            throw new BadRequestException("Invalid customer email");
        }

        @GetMapping("/test-errors/conflict")
        void throwConflict() {
            throw new ConflictException("Duplicate tag");
        }

        @GetMapping("/test-errors/illegal-argument")
        void throwIllegalArgument() {
            throw new IllegalArgumentException("Internal invariant violation");
        }
    }
}
