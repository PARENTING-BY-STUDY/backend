package com.parentingbystudy.backend.global.security;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.global.error.ErrorCode;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.time.Clock;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Configuration
public class SecurityConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, SessionService sessionService,
                                          SecurityErrorWriter errorWriter, Environment environment,
                                          CorsConfigurationSource corsConfigurationSource,
                                          @Value("${app.ai.service-token:}") String serviceToken,
                                          @Value("${app.debug.enabled:false}") boolean debugEnabled,
                                          @Value("${app.debug.admin-emails:}") String adminEmails) throws Exception {
        boolean debugAllowed = debugEnabled && !environment.acceptsProfiles(Profiles.of("prod"));
        Set<String> admins = Arrays.stream(adminEmails.split(","))
                .map(String::trim).filter(email -> !email.isEmpty()).collect(Collectors.toUnmodifiableSet());

        AuthenticationFilter filter = new AuthenticationFilter(sessionService, errorWriter,
                serviceToken, debugAllowed, admins);

        return http
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .csrf(csrf -> csrf.disable())
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .logout(logout -> logout.disable())
                .requestCache(cache -> cache.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, exception) ->
                                errorWriter.write(response, ErrorCode.AUTHENTICATION_REQUIRED))
                        .accessDeniedHandler((request, response, exception) ->
                                errorWriter.write(response, ErrorCode.ACCESS_DENIED)))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(SecurityRoutes.PUBLIC).permitAll()
                        .requestMatchers(SecurityRoutes.SERVICE).hasRole("SERVICE")
                        .requestMatchers(SecurityRoutes.DEBUG).hasRole("DEV")
                        .requestMatchers(SecurityRoutes.USER).hasRole("USER")
                        .anyRequest().denyAll())
                .addFilterBefore(filter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origins}") String origins) {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(Arrays.stream(origins.split(","))
                .map(String::trim).filter(value -> !value.isEmpty()).toList());
        configuration.setAllowedMethods(List.of("GET", "HEAD", "POST", "PUT", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "Idempotency-Key"));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/v1/**", configuration);
        return source;
    }
}
