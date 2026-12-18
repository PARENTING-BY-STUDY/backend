package com.parentingbystudy.backend.global.security;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import com.parentingbystudy.backend.global.error.ErrorResponse;
import com.parentingbystudy.backend.global.idempotency.IdempotencyKey;
import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongConsumer;

public class ResourceAccessInterceptor implements HandlerInterceptor {

    private final ResourceAccessService accessService;
    private final IdempotencyService idempotencyService;

    public ResourceAccessInterceptor(ResourceAccessService accessService, IdempotencyService idempotencyService) {
        this.accessService = accessService;
        this.idempotencyService = idempotencyService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(handler instanceof HandlerMethod) || authentication == null
                || !(authentication.getPrincipal() instanceof MemberPrincipal principal)) {
            return true;
        }

        String method = request.getMethod();
        boolean changesState = method.equals("POST") || method.equals("PUT") || method.equals("DELETE");
        UUID key = changesState
                ? IdempotencyKey.parse(request.getHeader(IdempotencyKey.HEADER),
                SecurityRoutes.IDEMPOTENCY_REQUIRED.matches(request))
                : null;
        String operation = method + " " + request.getRequestURI();

        Object variables = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (!(variables instanceof Map<?, ?> pathVariables)) {
            return true;
        }

        checkResource(pathVariables, "gameId", id -> accessService.requireGame(principal.memberId(), id),
                principal, operation, key);
        checkResource(pathVariables, "documentId", id -> accessService.requireDocument(principal.memberId(), id),
                principal, operation, key);
        checkResource(pathVariables, "archivedNoteId", id -> accessService.requireArchivedNote(principal.memberId(), id),
                principal, operation, key);
        if (request.getRequestURI().startsWith(request.getContextPath() + "/v1/flashcard-box/cards/")) {
            checkResource(pathVariables, "cardId", id -> accessService.requireSavedCard(principal.memberId(), id),
                    principal, operation, key);
        }
        return true;
    }

    private void checkResource(Map<?, ?> pathVariables, String name, LongConsumer check,
                               MemberPrincipal principal, String operation, UUID key) {
        Object value = pathVariables.get(name);
        if (value == null) {
            return;
        }

        long id;
        try {
            id = Long.parseLong(value.toString());
        } catch (NumberFormatException exception) {
            throw new BusinessException(ErrorCode.INVALID_INPUT,
                    List.of(new ErrorResponse.FieldError(
                            name, "정수 형식이어야 합니다.")));
        }

        try {
            check.accept(id);
        } catch (BusinessException exception) {
            // 자원 삭제 뒤 성공 응답을 복원해야 하므로 같은 회원·키·URI의 성공 기록만 예외로 허용한다.
            // 본문까지 일치하는지는 IdempotencyService.execute에서 최종 검증한다.
            if (exception.getErrorCode().getStatus() == HttpStatus.NOT_FOUND && key != null
                    && idempotencyService.hasCompletedRequest(principal.memberId(), key, operation)) {
                return;
            }
            throw exception;
        }
    }
}
