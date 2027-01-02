package com.businessos.sales;

import com.businessos.common.BadRequestException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.tenant.TenantMembershipRepository;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import com.businessos.tenant.TenantStatus;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The saved conversations. The owner may open any work's; everyone else their own work's. */
@Service
@Profile("!test")
@Transactional
public class AiHistoryService {

    private static final Set<String> PROVIDERS = Set.of("chatgpt", "claude", "grok");

    public record View(
            UUID id,
            UUID stepId,
            AiMessage.Role role,
            String provider,
            String content,
            List<AiMessage.Block> blocks,
            boolean approved) {}

    public record Session(String provider, String sessionId) {}

    /** A work with a conversation, and the services that have an approved answer. */
    public record Progress(UUID workId, List<UUID> approvedStepIds) {}

    private final TenantService tenantService;
    private final TenantRepository tenantRepository;
    private final TenantMembershipRepository memberships;
    private final JobRepository jobs;
    private final JobStepRepository steps;
    private final AiMessageRepository messages;
    private final AiSessionRepository sessions;

    public AiHistoryService(
            TenantService tenantService,
            TenantRepository tenantRepository,
            TenantMembershipRepository memberships,
            JobRepository jobs,
            JobStepRepository steps,
            AiMessageRepository messages,
            AiSessionRepository sessions) {
        this.tenantService = tenantService;
        this.tenantRepository = tenantRepository;
        this.memberships = memberships;
        this.jobs = jobs;
        this.steps = steps;
        this.messages = messages;
        this.sessions = sessions;
    }

    /**
     * The session this person may continue: theirs for the model of the last exchange, if the last
     * exchange was theirs. A session that missed anything said since is not offered, so that a new
     * one is started and sent the saved conversation.
     */
    @Transactional(readOnly = true)
    public List<Session> sessions(UUID userId, UUID tenantId, UUID jobId) {
        requireWork(userId, tenantId, jobId);
        return messages.findFirstByJobIdOrderByCreatedAtDescPositionDesc(jobId)
                .filter(last -> userId.equals(last.getCreatedBy()))
                .flatMap(last -> sessions.findByJobIdAndUserIdAndProvider(
                        jobId, userId, last.getProvider()))
                .map(session -> new Session(session.getProvider(), session.getSessionId()))
                .stream()
                .toList();
    }

    @Transactional(readOnly = true)
    public List<Progress> progress(UUID userId, UUID tenantId) {
        tenantService.requireActiveMembership(userId, tenantId);
        Map<UUID, List<AiMessage>> byJob = messages.findAllByTenantId(tenantId).stream()
                .collect(Collectors.groupingBy(AiMessage::getJobId));
        return byJob.entrySet().stream()
                .map(entry -> new Progress(
                        entry.getKey(),
                        entry.getValue().stream()
                                .filter(AiMessage::isApproved)
                                .map(AiMessage::getStepId)
                                .toList()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<View> history(UUID userId, UUID tenantId, UUID jobId) {
        requireWork(userId, tenantId, jobId);
        return messages.findAllByJobIdOrderByCreatedAtAscPositionAsc(jobId).stream()
                .map(message -> new View(
                        message.getId(), message.getStepId(), message.getRole(),
                        message.getProvider(), message.getContent(), message.getBlocks(),
                        message.isApproved()))
                .toList();
    }

    /** What was sent and what came back are kept together. */
    public void add(
            UUID userId, UUID tenantId, UUID jobId, UUID stepId, String provider,
            String text, List<AiMessage.Block> blocks, String reply, String sessionId) {
        lock(tenantId);
        requireWork(userId, tenantId, jobId);
        steps.findByIdAndTenantId(stepId, tenantId)
                .filter(step -> step.getJobId().equals(jobId))
                .orElseThrow(() -> new ResourceNotFoundException("Service not found"));
        if (!PROVIDERS.contains(provider)) {
            throw new BadRequestException("Choose a model");
        }
        String said = text == null ? "" : text.strip();
        List<AiMessage.Block> attached = blocks == null ? List.of() : blocks;
        if (said.isEmpty() && attached.isEmpty()) {
            throw new BadRequestException("Add something to send");
        }
        if (said.length() > 10_000 || attached.size() > 30 || tooLong(attached)
                || reply == null || reply.length() > 50_000) {
            throw new BadRequestException("This message is too long");
        }
        if (sessionId != null) {
            if (!sessionId.matches("[0-9a-zA-Z-]{8,64}")) {
                throw new BadRequestException("Bad session id");
            }
            AiSession session = sessions
                    .findByJobIdAndUserIdAndProvider(jobId, userId, provider)
                    .orElseGet(() -> new AiSession(tenantId, jobId, userId, provider));
            session.use(sessionId);
            sessions.save(session);
        }
        int next = messages.findAllByStepIdOrderByPosition(stepId).size();
        messages.save(new AiMessage(
                tenantId, jobId, stepId, next, AiMessage.Role.SENT, provider, said, attached));
        messages.save(new AiMessage(
                tenantId, jobId, stepId, next + 1, AiMessage.Role.REPLY, provider, reply,
                List.of()));
    }

    /** One approved answer for each service; approving another replaces it. */
    public void approve(UUID userId, UUID tenantId, UUID jobId, UUID messageId) {
        lock(tenantId);
        requireWork(userId, tenantId, jobId);
        AiMessage chosen = messages.findById(messageId)
                .filter(message -> message.getJobId().equals(jobId)
                        && message.getRole() == AiMessage.Role.REPLY)
                .orElseThrow(() -> new ResourceNotFoundException("Response not found"));
        messages.findAllByStepIdOrderByPosition(chosen.getStepId())
                .forEach(message -> message.approve(false));
        // The old approval has to be gone before the new one is written.
        messages.flush();
        chosen.approve(true);
    }

    private static boolean tooLong(List<AiMessage.Block> blocks) {
        return blocks.stream()
                .flatMap(block -> java.util.stream.Stream.of(
                        block.key(), block.label(), block.text(), block.image()))
                .filter(Objects::nonNull)
                .mapToInt(String::length)
                .sum() > 60_000;
    }

    private void requireWork(UUID userId, UUID tenantId, UUID jobId) {
        TenantRole role = tenantService.requireActiveMembership(userId, tenantId);
        Job job = jobs.findById(jobId)
                .filter(found -> found.getTenantId().equals(tenantId))
                .orElseThrow(() -> new ResourceNotFoundException("Work not found"));
        if (role != TenantRole.OWNER) {
            UUID member =
                    memberships.findByTenantIdAndUserId(tenantId, userId).orElseThrow().getId();
            if (!member.equals(job.getAssigneeMembershipId())) {
                throw new AccessDeniedException("This work is not assigned to you");
            }
        }
    }

    private void lock(UUID tenantId) {
        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
    }
}
