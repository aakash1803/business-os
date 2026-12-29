package com.businessos.config;

import com.businessos.auth.AuthenticatedUserPrincipal;
import com.businessos.auth.CognitoOidcUserService;
import com.businessos.auth.InactiveUserException;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Spring Security configuration for Cognito OAuth2 BFF authentication.
 */
@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(AuthProperties.class)
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            ClientRegistrationRepository clientRegistrationRepository,
            AuthProperties authProperties,
            ObjectProvider<CognitoOidcUserService> cognitoOidcUserServiceProvider,
            ObjectProvider<AppUserRepository> appUserRepositoryProvider)
            throws Exception {
        CognitoOidcUserService cognitoOidcUserService =
                cognitoOidcUserServiceProvider.getIfAvailable();
        AppUserRepository appUserRepository =
                appUserRepositoryProvider.getIfAvailable();

        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource(authProperties)))
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokenRepository(authProperties))
                        .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler()))
                .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/api/auth/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/invitations/inspect").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/public/pay/*").permitAll()
                        .requestMatchers("/oauth2/**", "/login/**", "/error").permitAll()
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().authenticated())
                .exceptionHandling(ex -> ex.defaultAuthenticationEntryPointFor(
                        new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                        new AntPathRequestMatcher("/api/**")))
                .oauth2Login(oauth2 -> {
                    oauth2
                            .authorizationEndpoint(authorization -> authorization
                                    .authorizationRequestResolver(
                                            pkceAuthorizationRequestResolver(clientRegistrationRepository)))
                            .defaultSuccessUrl(authProperties.frontendUrl(), true)
                            .failureHandler((request, response, exception) -> {
                                log.error(
                                        "OAuth2 login failed: exceptionClass={}, message={}",
                                        exception.getClass().getName(),
                                        exception.getMessage(),
                                        exception);
                                String errorCode = exception instanceof InactiveUserException
                                        ? "user_inactive"
                                        : "login_failed";
                                response.sendRedirect(buildFailureRedirectUrl(authProperties.frontendUrl(), errorCode));
                            });
                    if (cognitoOidcUserService != null) {
                        oauth2.userInfoEndpoint(userInfo -> userInfo.oidcUserService(cognitoOidcUserService));
                    }
                });

        if (appUserRepository != null) {
            http.addFilterBefore(new ActiveUserCheckFilter(appUserRepository), AuthorizationFilter.class);
        }

        return http.build();
    }

    @Bean
    OAuth2AuthorizationRequestResolver pkceAuthorizationRequestResolver(
            ClientRegistrationRepository clientRegistrationRepository) {
        DefaultOAuth2AuthorizationRequestResolver resolver =
                new DefaultOAuth2AuthorizationRequestResolver(
                        clientRegistrationRepository,
                        OAuth2AuthorizationRequestRedirectFilter.DEFAULT_AUTHORIZATION_REQUEST_BASE_URI);
        resolver.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());
        return resolver;
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(AuthProperties authProperties) {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(List.of(authProperties.frontendOrigin()));
        configuration.setAllowCredentials(true);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(
                List.of("Content-Type", "X-XSRF-TOKEN", "Accept", "Origin", "X-Requested-With"));

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    private static CookieCsrfTokenRepository csrfTokenRepository(AuthProperties authProperties) {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookieCustomizer(cookie -> cookie
                .path("/")
                .sameSite("Lax")
                .secure(authProperties.cookieSecure()));
        return repository;
    }

    private static String buildFailureRedirectUrl(String frontendUrl, String errorCode) {
        return UriComponentsBuilder.fromUriString(frontendUrl)
                .replaceQueryParam("authError", errorCode)
                .build()
                .toUriString();
    }

    /**
     * Rejects requests from authenticated sessions whose local {@code AppUser} is no longer active.
     */
    private static final class ActiveUserCheckFilter extends OncePerRequestFilter {

        private final AppUserRepository appUserRepository;

        private ActiveUserCheckFilter(AppUserRepository appUserRepository) {
            this.appUserRepository = appUserRepository;
        }

        @Override
        protected boolean shouldNotFilter(HttpServletRequest request) {
            String path = request.getRequestURI();
            return path == null
                    || !path.startsWith("/api/")
                    || "/api/auth/csrf".equals(path)
                    || "/api/auth/logout".equals(path);
        }

        @Override
        protected void doFilterInternal(
                HttpServletRequest request,
                HttpServletResponse response,
                FilterChain filterChain)
                throws ServletException, IOException {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication != null
                    && authentication.isAuthenticated()
                    && authentication.getPrincipal() instanceof AuthenticatedUserPrincipal localUser
                    && !appUserRepository.existsByIdAndStatus(localUser.getUserId(), AppUserStatus.ACTIVE)) {
                SecurityContextHolder.clearContext();
                HttpSession session = request.getSession(false);
                if (session != null) {
                    session.invalidate();
                }
                response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "User account is inactive");
                return;
            }
            filterChain.doFilter(request, response);
        }
    }

    /**
     * Eagerly resolves the deferred CSRF token so SPA clients receive the XSRF-TOKEN cookie.
     */
    private static final class CsrfCookieFilter extends OncePerRequestFilter {

        @Override
        protected void doFilterInternal(
                HttpServletRequest request,
                HttpServletResponse response,
                FilterChain filterChain)
                throws ServletException, IOException {
            CsrfToken csrfToken = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
            if (csrfToken != null) {
                csrfToken.getToken();
            }
            filterChain.doFilter(request, response);
        }
    }
}
