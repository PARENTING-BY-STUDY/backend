package com.parentingbystudy.backend.global.security;

import com.parentingbystudy.backend.auth.service.SessionService;
import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.cors.CorsUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

public class AuthenticationFilter extends OncePerRequestFilter {

    private final SessionService sessionService;
    private final SecurityErrorWriter errorWriter;
    private final String serviceToken;
    private final boolean debugEnabled;
    private final Set<String> adminEmails;

    public AuthenticationFilter(SessionService sessionService, SecurityErrorWriter errorWriter, String serviceToken,
                                boolean debugEnabled, Set<String> adminEmails) {
        this.sessionService = sessionService;
        this.errorWriter = errorWriter;
        this.serviceToken = serviceToken;
        this.debugEnabled = debugEnabled;
        this.adminEmails = adminEmails.stream()
                .map(email -> email.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return CorsUtils.isPreFlightRequest(request) || !SecurityRoutes.requiresAuthentication(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication;
        try {
            authentication = authenticate(request);
        } catch (BusinessException exception) {
            SecurityContextHolder.clearContext();
            errorWriter.write(response, exception.getErrorCode());
            return;
        } catch (RuntimeException exception) {
            SecurityContextHolder.clearContext();
            logger.error("인증 처리 중 서버 내부 오류가 발생했습니다.", exception);
            errorWriter.write(response, ErrorCode.INTERNAL_SERVER_ERROR);
            return;
        }

        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        try {
            chain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private Authentication authenticate(HttpServletRequest request) {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (SecurityRoutes.SERVICE.matches(request)) {
            return authenticateService(authorization);
        }

        boolean debugRequest = SecurityRoutes.DEBUG.matches(request);
        if (debugRequest && !debugEnabled) {
            throw new BusinessException(ErrorCode.API_NOT_FOUND);
        }

        SessionService.AuthenticatedSession session = sessionService.authenticate(BearerToken.require(authorization));
        if (session.withdrawalPending() && !SecurityRoutes.WITHDRAWAL_ALLOWED.matches(request)) {
            throw new BusinessException(ErrorCode.WITHDRAWAL_PENDING);
        }

        MemberPrincipal principal = session.principal();
        boolean developer = debugEnabled && principal.email() != null
                && adminEmails.contains(principal.email().toLowerCase(Locale.ROOT));
        if (debugRequest && !developer) {
            throw new BusinessException(ErrorCode.DEVELOPER_ONLY);
        }

        List<SimpleGrantedAuthority> roles = developer
                ? List.of(new SimpleGrantedAuthority("ROLE_USER"), new SimpleGrantedAuthority("ROLE_DEV"))
                : List.of(new SimpleGrantedAuthority("ROLE_USER"));
        return UsernamePasswordAuthenticationToken.authenticated(principal, null, roles);
    }

    private Authentication authenticateService(String authorization) {
        String token = BearerToken.optional(authorization);
        if (serviceToken.isBlank() || token == null
                || !MessageDigest.isEqual(serviceToken.getBytes(StandardCharsets.UTF_8),
                token.getBytes(StandardCharsets.UTF_8))) {
            throw new BusinessException(ErrorCode.SERVICE_AUTH_FAILED);
        }

        return UsernamePasswordAuthenticationToken.authenticated("SERVICE", null,
                List.of(new SimpleGrantedAuthority("ROLE_SERVICE")));
    }
}
