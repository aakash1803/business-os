package com.businessos.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.converter.FormHttpMessageConverter;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.client.endpoint.RestClientAuthorizationCodeTokenResponseClient;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AccessTokenResponse;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationExchange;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationResponse;
import org.springframework.security.oauth2.core.endpoint.PkceParameterNames;
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityAndAuthTests {

    private static final String SESSION_AUTH_REQUEST_ATTR =
            "org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizationRequestRepository.AUTHORIZATION_REQUEST";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ClientRegistrationRepository clientRegistrationRepository;

    @Test
    void healthEndpointIsPubliclyAccessible() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void unauthenticatedApiMeReturns401InsteadOfRedirect() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void authenticatedApiMeReturnsUserClaimsWithoutTokensOrSecrets() throws Exception {
        mockMvc.perform(get("/api/auth/me").with(oidcLogin().idToken(token -> token
                        .subject("user-sub-123")
                        .claim("email", "ada@example.com")
                        .claim("name", "Ada Lovelace")
                        .claim("cognito:username", "ada")
                        .claim("email_verified", true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sub").value("user-sub-123"))
                .andExpect(jsonPath("$.email").value("ada@example.com"))
                .andExpect(jsonPath("$.name").value("Ada Lovelace"))
                .andExpect(jsonPath("$.username").value("ada"))
                .andExpect(jsonPath("$.emailVerified").value(true))
                .andExpect(jsonPath("$.idToken").doesNotExist())
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(jsonPath("$.clientSecret").doesNotExist());
    }

    @Test
    void csrfEndpointMaterializesXsrfCookieAndPostRequiresValidToken() throws Exception {
        MvcResult csrfResult = mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isNoContent())
                .andExpect(cookie().exists("XSRF-TOKEN"))
                .andExpect(cookie().httpOnly("XSRF-TOKEN", false))
                .andExpect(cookie().path("XSRF-TOKEN", "/"))
                .andExpect(cookie().secure("XSRF-TOKEN", false))
                .andReturn();

        Cookie xsrfCookie = csrfResult.getResponse().getCookie("XSRF-TOKEN");
        assertThat(xsrfCookie).isNotNull();
        assertThat(xsrfCookie.getValue()).isNotBlank();
        assertThat(xsrfCookie.getAttribute("SameSite")).isEqualTo("Lax");

        // Request attribute exposes XOR-masked token (BREACH protection), distinct from raw cookie value
        CsrfToken requestCsrfToken =
                (CsrfToken) csrfResult.getRequest().getAttribute(CsrfToken.class.getName());
        assertThat(requestCsrfToken).isNotNull();
        String maskedToken = requestCsrfToken.getToken();
        assertThat(maskedToken).isNotBlank();
        assertThat(maskedToken).isNotEqualTo(xsrfCookie.getValue());

        // Missing CSRF token on authenticated POST must fail with 403
        mockMvc.perform(post("/api/auth/logout").with(oidcLogin()))
                .andExpect(status().isForbidden());

        // Invalid CSRF header on authenticated POST must fail with 403
        mockMvc.perform(post("/api/auth/logout")
                        .with(oidcLogin())
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", "invalid-token"))
                .andExpect(status().isForbidden());

        // Unauthenticated POST with valid CSRF cookie/header must return 401
        mockMvc.perform(post("/api/auth/logout")
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue()))
                .andExpect(status().isUnauthorized());

        // Authenticated POST with raw XSRF-TOKEN cookie in X-XSRF-TOKEN header succeeds
        MockHttpSession spaSession = new MockHttpSession();
        mockMvc.perform(post("/api/auth/logout")
                        .session(spaSession)
                        .with(oidcLogin())
                        .cookie(xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue()))
                .andExpect(status().isOk())
                .andExpect(cookie().maxAge("JSESSIONID", 0))
                .andExpect(jsonPath("$.logoutUrl").value(
                        "https://test.auth.ap-south-1.amazoncognito.com/logout?client_id=test-client-id&logout_uri=http://localhost:5173/"));

        assertThat(spaSession.isInvalid()).isTrue();

        // Non-header form submission with XOR-masked _csrf parameter also resolves via delegate
        MockHttpSession formSession = new MockHttpSession();
        mockMvc.perform(post("/api/auth/logout")
                        .session(formSession)
                        .with(oidcLogin())
                        .cookie(xsrfCookie)
                        .param("_csrf", maskedToken))
                .andExpect(status().isOk());

        assertThat(formSession.isInvalid()).isTrue();
    }

    @Test
    void corsAllowsConfiguredFrontendOriginWithCredentialsAndRejectsUnknownOrigin() throws Exception {
        mockMvc.perform(options("/api/auth/me")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Content-Type,X-XSRF-TOKEN"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, not("*")))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS, containsString("X-XSRF-TOKEN")));

        mockMvc.perform(options("/api/auth/me")
                        .header(HttpHeaders.ORIGIN, "https://untrusted.example.com")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    void oauth2AuthorizationRequestIncludesPkceS256AndRetainsCodeVerifierForTokenExchange() throws Exception {
        MvcResult authResult = mockMvc.perform(get("/oauth2/authorization/cognito"))
                .andExpect(status().isFound())
                .andReturn();

        String location = authResult.getResponse().getHeader(HttpHeaders.LOCATION);
        assertThat(location).isNotNull();

        MultiValueMap<String, String> queryParams =
                UriComponentsBuilder.fromUriString(location).build().getQueryParams();
        assertThat(location).startsWith("https://test.auth.ap-south-1.amazoncognito.com/oauth2/authorize");
        assertThat(queryParams.getFirst("response_type")).isEqualTo("code");
        assertThat(queryParams.getFirst("client_id")).isEqualTo("test-client-id");
        assertThat(queryParams.getFirst(PkceParameterNames.CODE_CHALLENGE_METHOD)).isEqualTo("S256");

        String codeChallenge = queryParams.getFirst(PkceParameterNames.CODE_CHALLENGE);
        assertThat(codeChallenge).isNotBlank();

        MockHttpSession session = (MockHttpSession) authResult.getRequest().getSession(false);
        assertThat(session).isNotNull();

        OAuth2AuthorizationRequest savedAuthRequest =
                (OAuth2AuthorizationRequest) session.getAttribute(SESSION_AUTH_REQUEST_ATTR);
        assertThat(savedAuthRequest).isNotNull();

        String codeVerifier = savedAuthRequest.getAttribute(PkceParameterNames.CODE_VERIFIER);
        assertThat(codeVerifier).isNotBlank();

        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(codeVerifier.getBytes(StandardCharsets.US_ASCII));
        String expectedChallenge = Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        assertThat(codeChallenge).isEqualTo(expectedChallenge);

        // Verify token exchange sends client_secret_basic AND retained code_verifier
        ClientRegistration registration = clientRegistrationRepository.findByRegistrationId("cognito");
        OAuth2AuthorizationResponse authorizationResponse = OAuth2AuthorizationResponse
                .success("test-auth-code")
                .redirectUri(savedAuthRequest.getRedirectUri())
                .state(savedAuthRequest.getState())
                .build();
        OAuth2AuthorizationCodeGrantRequest grantRequest = new OAuth2AuthorizationCodeGrantRequest(
                registration,
                new OAuth2AuthorizationExchange(savedAuthRequest, authorizationResponse));

        RestClient.Builder restClientBuilder = RestClient.builder()
                .messageConverters(converters -> {
                    converters.clear();
                    converters.add(new FormHttpMessageConverter());
                    converters.add(new OAuth2AccessTokenResponseHttpMessageConverter());
                });
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(restClientBuilder).build();

        String expectedBasicAuth = "Basic " + Base64.getEncoder().encodeToString(
                "test-client-id:test-client-secret".getBytes(StandardCharsets.UTF_8));

        mockServer.expect(requestTo("https://test.auth.ap-south-1.amazoncognito.com/oauth2/token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, expectedBasicAuth))
                .andExpect(content().formDataContains(Map.of(
                        "grant_type", "authorization_code",
                        "code", "test-auth-code",
                        "redirect_uri", savedAuthRequest.getRedirectUri(),
                        PkceParameterNames.CODE_VERIFIER, codeVerifier)))
                .andRespond(withSuccess(
                        "{\"access_token\":\"mock-access\",\"token_type\":\"Bearer\",\"expires_in\":3600}",
                        MediaType.APPLICATION_JSON));

        RestClientAuthorizationCodeTokenResponseClient tokenClient =
                new RestClientAuthorizationCodeTokenResponseClient();
        tokenClient.setRestClient(restClientBuilder.build());

        OAuth2AccessTokenResponse tokenResponse = tokenClient.getTokenResponse(grantRequest);
        assertThat(tokenResponse.getAccessToken().getTokenValue()).isEqualTo("mock-access");
        mockServer.verify();
    }
}
