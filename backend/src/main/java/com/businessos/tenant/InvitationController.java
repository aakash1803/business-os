package com.businessos.tenant;

import com.businessos.auth.AuthenticatedUserPrincipal;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for public invitation inspection and authenticated Cognito invitation acceptance.
 */
@RestController
@Profile("!test")
@RequestMapping("/api/invitations")
public class InvitationController {

    private final TenantTeamService tenantTeamService;

    public InvitationController(TenantTeamService tenantTeamService) {
        this.tenantTeamService = tenantTeamService;
    }

    @PostMapping("/inspect")
    public ResponseEntity<InvitationInspectionResponse> inspectInvitation(
            @Valid @RequestBody InvitationTokenRequest request) {
        TenantTeamService.InvitationInspectionResult result =
                tenantTeamService.inspectInvitation(request.token());
        return ResponseEntity.ok(InvitationInspectionResponse.from(result));
    }

    @PostMapping("/accept")
    public ResponseEntity<AcceptInvitationResponse> acceptInvitation(
            @AuthenticationPrincipal Object principal,
            @Valid @RequestBody InvitationTokenRequest request) {
        if (!(principal instanceof AuthenticatedUserPrincipal localUser)
                || !(principal instanceof OidcUser oidcUser)) {
            throw new AuthenticationCredentialsNotFoundException(
                    "Authenticated Cognito OIDC principal is required");
        }

        UUID userId = AuthenticatedUserPrincipal.requireUserId(localUser);
        String authenticatedEmail = oidcUser.getEmail();
        boolean emailVerified = Boolean.TRUE.equals(oidcUser.getEmailVerified());

        TenantTeamService.InvitationAcceptanceResult result =
                tenantTeamService.acceptInvitation(
                        userId, authenticatedEmail, emailVerified, request.token());
        return ResponseEntity.ok(AcceptInvitationResponse.from(result));
    }
}
