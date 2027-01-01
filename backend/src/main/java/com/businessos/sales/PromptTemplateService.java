package com.businessos.sales;

import com.businessos.common.BadRequestException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Everyone in the business uses the prompts; only the owner writes them. */
@Service
@Profile("!test")
@Transactional
public class PromptTemplateService {

    public record View(UUID id, String name, PromptTemplate.Kind kind, String body) {}

    private final TenantService tenantService;
    private final PromptTemplateRepository prompts;

    public PromptTemplateService(TenantService tenantService, PromptTemplateRepository prompts) {
        this.tenantService = tenantService;
        this.prompts = prompts;
    }

    @Transactional(readOnly = true)
    public List<View> list(UUID userId, UUID tenantId) {
        tenantService.requireActiveMembership(userId, tenantId);
        return prompts.findAllByTenantIdOrderByName(tenantId).stream()
                .map(prompt -> new View(
                        prompt.getId(), prompt.getName(), prompt.getKind(), prompt.getBody()))
                .toList();
    }

    /** A null id adds a new prompt. */
    public void save(
            UUID userId, UUID tenantId, UUID id, String name, PromptTemplate.Kind kind,
            String body) {
        requireOwner(userId, tenantId);
        String title = required(name, 100, "a name");
        String text = required(body, 4000, "the prompt");
        if (kind == null) {
            throw new BadRequestException("Choose the step it is for");
        }
        PromptTemplate prompt =
                id == null ? new PromptTemplate(tenantId) : find(tenantId, id);
        prompt.change(title, kind, text);
        prompts.save(prompt);
    }

    public void delete(UUID userId, UUID tenantId, UUID id) {
        requireOwner(userId, tenantId);
        prompts.delete(find(tenantId, id));
    }

    private void requireOwner(UUID userId, UUID tenantId) {
        if (tenantService.requireActiveMembership(userId, tenantId) != TenantRole.OWNER) {
            throw new AccessDeniedException("Only the owner can change prompts");
        }
    }

    private PromptTemplate find(UUID tenantId, UUID id) {
        return prompts.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Prompt not found"));
    }

    private static String required(String value, int max, String what) {
        String text = value == null ? "" : value.strip();
        if (text.isEmpty() || text.length() > max) {
            throw new BadRequestException("Enter " + what + ", up to " + max + " characters");
        }
        return text;
    }
}
