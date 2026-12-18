package com.parentingbystudy.backend.global.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

final class SecurityRoutes {

    static final RequestMatcher PUBLIC = new OrRequestMatcher(
            route(HttpMethod.POST, "/v1/auth/signup"),
            route(HttpMethod.POST, "/v1/auth/login"),
            route(HttpMethod.POST, "/v1/auth/social/{provider}"),
            route(HttpMethod.POST, "/v1/auth/social/complete"),
            route(HttpMethod.GET, "/v1/auth/nickname-suggestions"),
            route(HttpMethod.POST, "/v1/auth/password-reset-requests"),
            route(HttpMethod.POST, "/v1/auth/password-resets"),
            route(HttpMethod.POST, "/v1/auth/logout"),
            route(HttpMethod.GET, "/actuator/health"),
            route(HttpMethod.GET, "/actuator/health/**")
    );

    static final RequestMatcher USER = PathPatternRequestMatcher.pathPattern("/v1/**");
    static final RequestMatcher DEBUG = PathPatternRequestMatcher.pathPattern("/v1/debug/**");
    static final RequestMatcher SERVICE = PathPatternRequestMatcher.pathPattern("/internal/**");
    static final RequestMatcher WITHDRAWAL_ALLOWED = new OrRequestMatcher(
            route(HttpMethod.GET, "/v1/members/me/entry"),
            route(HttpMethod.POST, "/v1/auth/logout"),
            route(HttpMethod.DELETE, "/v1/members/me/withdrawal")
    );

    // 필수 헤더로 명시된 API에만 누락 오류를 적용한다 (API 명세서 공통 규칙).
    static final RequestMatcher IDEMPOTENCY_REQUIRED = new OrRequestMatcher(
            route(HttpMethod.POST, "/v1/subscriptions"),
            route(HttpMethod.POST, "/v1/games/{gameId}/items/{itemId}/uses"),
            route(HttpMethod.POST, "/v1/games/{gameId}/bundles/purchases"),
            route(HttpMethod.POST, "/v1/games/{gameId}/years/{year}/festival/matches/{matchId}/forfeits"),
            route(HttpMethod.POST, "/v1/games/{gameId}/shops/{shopType}/purchases"),
            route(HttpMethod.POST, "/v1/games/{gameId}/subjects/{documentId}/subtopic-advances"),
            route(HttpMethod.POST, "/v1/games/{gameId}/years/{year}/festival/matches/{matchId}/word-puzzle/submissions"),
            route(HttpMethod.POST, "/v1/games/{gameId}/runaway/return"),
            route(HttpMethod.POST, "/v1/games/{gameId}/years/{year}/festival/matches/{matchId}/speed-bell/strikes"),
            route(HttpMethod.POST, "/v1/games/{gameId}/years/{year}/festival/matches/{matchId}/pinpoint/submissions"),
            route(HttpMethod.POST, "/v1/games/{gameId}/years/{year}/festival/matches/{matchId}/speed-bingo/submissions"),
            route(HttpMethod.POST, "/v1/games/{gameId}/snacks"),
            route(HttpMethod.POST, "/v1/games/{gameId}/years/{year}/festival/content-retries"),
            route(HttpMethod.POST, "/v1/games/{gameId}/chat/messages"),
            route(HttpMethod.POST, "/v1/games/{gameId}/years/{year}/festival/skips"),
            route(HttpMethod.POST, "/v1/games/{gameId}/quiz-attempts/{attemptId}/questions/{questionId}/hints"),
            route(HttpMethod.POST, "/v1/games/{gameId}/activity-slots/{slotId}/rest-completions"),
            route(HttpMethod.POST, "/v1/games/{gameId}/years/{year}/festival/selections"),
            route(HttpMethod.POST, "/v1/games/{gameId}/subtopics/{subtopicId}/entries"),
            route(HttpMethod.POST, "/v1/documents"),
            route(HttpMethod.POST, "/v1/games/{gameId}/quiz-attempts/{attemptId}/questions/{questionId}/answers"),
            route(HttpMethod.POST, "/v1/presets/{presetId}/selections"),
            route(HttpMethod.POST, "/v1/documents/{documentId}/retries"),
            route(HttpMethod.PUT, "/v1/members/me/nickname"),
            route(HttpMethod.POST, "/v1/debug/games/{gameId}/festival-runs"),
            route(HttpMethod.POST, "/v1/debug/games/{gameId}/judgments"),
            route(HttpMethod.PUT, "/v1/debug/games/{gameId}/stats"),
            route(HttpMethod.POST, "/v1/debug/games/{gameId}/time-jumps"),
            route(HttpMethod.POST, "/v1/games"),
            route(HttpMethod.POST, "/v1/games/{gameId}/resets"),
            route(HttpMethod.POST, "/v1/games/{gameId}/activity-slots/{slotId}/quiz-attempts")
    );

    private SecurityRoutes() {
    }

    private static RequestMatcher route(HttpMethod method, String path) {
        return PathPatternRequestMatcher.pathPattern(method, path);
    }

    static boolean requiresAuthentication(HttpServletRequest request) {
        return !PUBLIC.matches(request) && (USER.matches(request) || SERVICE.matches(request));
    }
}
