package com.kyclite.onboarding.security;

import com.kyclite.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Stateless bearer-token security.
 *
 * <p>CSRF protection is disabled because there is no cookie and no session to forge
 * against: the token travels in an Authorization header the browser will not attach on
 * its own. Sessions are stateless for the same reason.
 *
 * <p>Authorisation is expressed with {@code @PreAuthorize} on the controller methods
 * rather than as URL patterns here, so the rule sits next to the operation it guards and
 * cannot drift when a path changes.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtFilter) {
        this.jwtFilter = jwtFilter;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer -> AbstractHttpConfigurer.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/api/v1/auth/login",
                                "/actuator/health/**",
                                "/actuator/info",
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                // GraphiQL and the GraphQL endpoint are enabled only on the
                                // dev profile; the property controls exposure, not this rule.
                                "/graphiql/**")
                        .permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint((request, response, ex) ->
                                writeProblem(response, HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHENTICATED,
                                        "A valid bearer token is required", request.getRequestURI()))
                        .accessDeniedHandler((request, response, ex) ->
                                writeProblem(response, HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN_ROLE,
                                        "The authenticated role may not perform this action",
                                        request.getRequestURI())))
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    /**
     * Security failures are emitted in the same RFC 7807 shape as every other error, so
     * the frontend has one error path rather than two.
     */
    private void writeProblem(HttpServletResponse response,
                              HttpStatus status,
                              ErrorCode code,
                              String detail,
                              String path) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.getWriter().write("""
                {"type":"https://kyc-lite.internal/problems/%s","title":"%s","status":%d,\
                "detail":"%s","errorCode":"%s","timestamp":"%s","path":"%s"}"""
                .formatted(code.name().toLowerCase(java.util.Locale.ROOT).replace('_', '-'),
                        status.getReasonPhrase(), status.value(), detail, code.name(),
                        Instant.now(), path));
    }
}
