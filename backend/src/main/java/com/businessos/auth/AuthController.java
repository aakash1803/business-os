package com.businessos.auth;

import com.businessos.config.AuthProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Endpoints for SPA CSRF bootstrap, current user session lookup, and BFF logout.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final String COGNITO_REGISTRATION_ID = "cognito";

    private final AuthProperties authProperties;
    private final ClientRegistrationRepository clientRegistrationRepository;
    private final OAuth2AuthorizedClientService authorizedClientService;
    private final SecurityContextLogoutHandler logoutHandler = new SecurityContextLogoutHandler();

    public AuthController(
            AuthProperties authProperties,
            ClientRegistrationRepository clientRegistrationRepository,
            OAuth2AuthorizedClientService authorizedClientService) {
        this.authProperties = authProperties;
        this.clientRegistrationRepository = clientRegistrationRepository;
        this.authorizedClientService = authorizedClientService;
    }

    @GetMapping("/csrf")
    public ResponseEntity<Void> csrf(CsrfToken csrfToken) {
        csrfToken.getToken();
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public ResponseEntity<AuthUserResponse> me(@AuthenticationPrincipal OidcUser oidcUser) {
        if (oidcUser == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        String username = oidcUser.getClaimAsString("cognito:username");
        if (username == null) {
            username = oidcUser.getPreferredUsername();
        }
        if (username == null) {
            username = oidcUser.getName();
        }
        AuthUserResponse user = new AuthUserResponse(
                oidcUser.getSubject(),
                oidcUser.getEmail(),
                oidcUser.getFullName(),
                username,
                oidcUser.getEmailVerified());
        return ResponseEntity.ok(user);
    }

    @PostMapping("/logout")
    public ResponseEntity<LogoutResponse> logout(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication) {
        if (authentication instanceof OAuth2AuthenticationToken oauth2Token) {
            authorizedClientService.removeAuthorizedClient(
                    oauth2Token.getAuthorizedClientRegistrationId(),
                    oauth2Token.getName());
        }

        logoutHandler.logout(request, response, authentication);

        ResponseCookie expiredSessionCookie = ResponseCookie.from("JSESSIONID", "")
                .path("/")
                .maxAge(0)
                .httpOnly(true)
                .sameSite("Lax")
                .secure(authProperties.cookieSecure())
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, expiredSessionCookie.toString());

        ClientRegistration cognitoRegistration =
                clientRegistrationRepository.findByRegistrationId(COGNITO_REGISTRATION_ID);
        String logoutUrl = UriComponentsBuilder.fromUriString(authProperties.cognitoDomain())
                .path("/logout")
                .queryParam("client_id", cognitoRegistration.getClientId())
                .queryParam("logout_uri", authProperties.logoutRedirectUri())
                .build()
                .encode()
                .toUriString();

        return ResponseEntity.ok(new LogoutResponse(logoutUrl));
    }
}
