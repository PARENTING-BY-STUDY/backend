package com.parentingbystudy.backend.global.error;

import org.springframework.context.MessageSourceResolvable;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.validation.Errors;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.ArrayList;
import java.util.List;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    // API별 입력값 오류를 지정하고 형식 오류가 별도 코드인 명세에도 대응한다 (AUTH-API-008).
    @Target({ElementType.METHOD, ElementType.PARAMETER})
    @Retention(RetentionPolicy.RUNTIME)
    public @interface ValidationCode {
        ErrorCode value();

        boolean includeBindingErrors() default true;
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusinessException(BusinessException exception) {
        ErrorCode code = exception.getErrorCode();
        if (code.getStatus() == HttpStatus.INTERNAL_SERVER_ERROR) {
            return internalServerError(exception);
        }

        return ResponseEntity.status(code.getStatus())
                .body(ErrorResponse.of(code, exception.getMessage(), exception.getFieldErrors()));
    }

    @ExceptionHandler({BadCredentialsException.class, UsernameNotFoundException.class})
    public ResponseEntity<ErrorResponse> handleInvalidCredentials(AuthenticationException exception) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ErrorResponse.of(ErrorCode.INVALID_CREDENTIALS));
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ErrorResponse> handleAuthenticationException(AuthenticationException exception) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ErrorResponse.of(ErrorCode.AUTHENTICATION_REQUIRED));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDeniedException(AccessDeniedException exception) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ErrorResponse.of(ErrorCode.ACCESS_DENIED));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpectedException(Exception exception) {
        return internalServerError(exception);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception exception,
            Object body,
            HttpHeaders headers,
            HttpStatusCode statusCode,
            WebRequest request
    ) {
        ErrorResponse response;
        if (statusCode.value() == HttpStatus.BAD_REQUEST.value()) {
            ErrorCode code = validationCode(exception, request);
            response = ErrorResponse.of(code, fieldErrors(exception));
        } else {
            ErrorCode code = switch (statusCode.value()) {
                case 401 -> ErrorCode.AUTHENTICATION_REQUIRED;
                case 403 -> ErrorCode.ACCESS_DENIED;
                case 404 -> ErrorCode.API_NOT_FOUND;
                case 413 -> ErrorCode.FILE_TOO_LARGE;
                case 415 -> ErrorCode.FILE_TYPE_UNSUPPORTED;
                default -> statusCode.is4xxClientError()
                        ? ErrorCode.INVALID_INPUT : ErrorCode.INTERNAL_SERVER_ERROR;
            };

            if (statusCode.is5xxServerError()) {
                logger.error("서버 내부 오류가 발생했습니다.", exception);
            }
            response = new ErrorResponse(statusCode.value(), code.getCode(), code.getMessage(), null);
        }

        return super.handleExceptionInternal(exception, response, headers, statusCode, request);
    }

    private ResponseEntity<ErrorResponse> internalServerError(Exception exception) {
        logger.error("서버 내부 오류가 발생했습니다.", exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ErrorResponse.of(ErrorCode.INTERNAL_SERVER_ERROR));
    }

    private ErrorCode validationCode(Exception exception, WebRequest request) {
        Object handler = request.getAttribute(
                HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        HandlerMethod method = handler instanceof HandlerMethod handlerMethod ? handlerMethod : null;
        ValidationCode methodCode = method == null ? null : method.getMethodAnnotation(ValidationCode.class);

        if (exception instanceof MissingRequestHeaderException missing
                && IDEMPOTENCY_KEY.equalsIgnoreCase(missing.getHeaderName())) {
            return ErrorCode.INVALID_INPUT;
        }

        if (exception instanceof MethodArgumentTypeMismatchException mismatch) {
            return validationCode(mismatch.getParameter(), methodCode, true);
        }

        if (exception instanceof MethodArgumentNotValidException invalid) {
            boolean bindingFailure = invalid.getBindingResult().getFieldErrors().stream()
                    .anyMatch(FieldError::isBindingFailure);
            return validationCode(invalid.getParameter(), methodCode, bindingFailure);
        }

        if (exception instanceof HandlerMethodValidationException invalid) {
            List<ErrorCode> codes = new ArrayList<>();
            for (ParameterValidationResult result : invalid.getParameterValidationResults()) {
                boolean bindingFailure = result instanceof ParameterErrors errors
                        && errors.getFieldErrors().stream().anyMatch(FieldError::isBindingFailure);
                codes.add(validationCode(result.getMethodParameter(), methodCode, bindingFailure));
            }
            if (!invalid.getCrossParameterValidationResults().isEmpty()) {
                codes.add(validationCode(null, methodCode, false));
            }
            return codes.stream().distinct().count() == 1 ? codes.getFirst() : ErrorCode.INVALID_INPUT;
        }

        if (exception instanceof MissingRequestHeaderException missing) {
            return validationCode(missing.getParameter(), methodCode, true);
        }

        if (exception instanceof MissingServletRequestParameterException missing) {
            return validationCode(missing.getMethodParameter(), methodCode, true);
        }

        if (exception instanceof HttpMessageNotReadableException && method != null) {
            for (MethodParameter parameter : method.getMethodParameters()) {
                if (parameter.hasParameterAnnotation(RequestBody.class)) {
                    return validationCode(parameter, methodCode, true);
                }
            }
        }

        return validationCode(null, methodCode, true);
    }

    private ErrorCode validationCode(MethodParameter parameter, ValidationCode methodCode, boolean bindingError) {
        ValidationCode code = methodCode;
        if (parameter != null) {
            // 공통 키 자체의 오류는 개별 API의 입력 오류 코드와 구분한다.
            if (parameter.hasParameterAnnotation(RequestHeader.class)
                    && IDEMPOTENCY_KEY.equalsIgnoreCase(parameterName(parameter))) {
                return ErrorCode.INVALID_INPUT;
            }

            ValidationCode parameterCode = parameter.getParameterAnnotation(ValidationCode.class);
            if (parameterCode != null) {
                code = parameterCode;
            }
        }

        if (code == null || code.value().getStatus() != HttpStatus.BAD_REQUEST
                || (bindingError && !code.includeBindingErrors())) {
            return ErrorCode.INVALID_INPUT;
        }
        return code.value();
    }

    private List<ErrorResponse.FieldError> fieldErrors(Exception exception) {
        if (exception instanceof MethodArgumentNotValidException invalid) {
            return bindingErrors(invalid.getBindingResult());
        }

        if (exception instanceof HandlerMethodValidationException invalid) {
            return methodErrors(invalid);
        }

        if (exception instanceof MissingServletRequestParameterException missing) {
            return List.of(new ErrorResponse.FieldError(missing.getParameterName(), "필수 입력값입니다."));
        }

        if (exception instanceof MissingRequestHeaderException missing) {
            return List.of(new ErrorResponse.FieldError(missing.getHeaderName(), "필수 헤더입니다."));
        }

        if (exception instanceof MissingServletRequestPartException missing) {
            return List.of(new ErrorResponse.FieldError(missing.getRequestPartName(), "필수 입력값입니다."));
        }

        if (exception instanceof MethodArgumentTypeMismatchException mismatch) {
            return List.of(new ErrorResponse.FieldError(mismatch.getName(), "입력값 형식을 확인해 주세요."));
        }

        if (exception instanceof HttpMessageNotReadableException) {
            return List.of(new ErrorResponse.FieldError("body", "요청 본문 형식을 확인해 주세요."));
        }

        return List.of();
    }

    private List<ErrorResponse.FieldError> bindingErrors(Errors errors) {
        return errors.getAllErrors().stream()
                .map(error -> {
                    if (error instanceof FieldError fieldError) {
                        String reason = fieldError.isBindingFailure()
                                ? "입력값 형식을 확인해 주세요." : reason(fieldError);
                        return new ErrorResponse.FieldError(fieldError.getField(), reason);
                    }
                    return new ErrorResponse.FieldError("body", reason(error));
                })
                .toList();
    }

    private List<ErrorResponse.FieldError> methodErrors(HandlerMethodValidationException exception) {
        List<ErrorResponse.FieldError> errors = new ArrayList<>();
        for (ParameterValidationResult result : exception.getParameterValidationResults()) {
            if (result instanceof ParameterErrors parameterErrors) {
                errors.addAll(bindingErrors(parameterErrors));
                continue;
            }

            String parameterName = parameterName(result.getMethodParameter());
            for (MessageSourceResolvable error : result.getResolvableErrors()) {
                errors.add(new ErrorResponse.FieldError(parameterName, reason(error)));
            }
        }

        for (MessageSourceResolvable error : exception.getCrossParameterValidationResults()) {
            errors.add(new ErrorResponse.FieldError("body", reason(error)));
        }
        return errors;
    }

    private String parameterName(MethodParameter parameter) {
        // fieldErrors는 Java 변수명보다 실제 HTTP 입력값 이름을 사용한다.
        RequestHeader header = parameter.getParameterAnnotation(RequestHeader.class);
        if (header != null) {
            return parameterName(parameter, header.name(), header.value());
        }
        RequestParam requestParam = parameter.getParameterAnnotation(RequestParam.class);
        if (requestParam != null) {
            return parameterName(parameter, requestParam.name(), requestParam.value());
        }
        PathVariable pathVariable = parameter.getParameterAnnotation(PathVariable.class);
        if (pathVariable != null) {
            return parameterName(parameter, pathVariable.name(), pathVariable.value());
        }
        return parameterName(parameter, "", "");
    }

    private String parameterName(MethodParameter parameter, String name, String value) {
        if (!name.isBlank()) {
            return name;
        }
        if (!value.isBlank()) {
            return value;
        }
        String parameterName = parameter.getParameterName();
        return parameterName == null ? "arg" + parameter.getParameterIndex() : parameterName;
    }

    private String reason(MessageSourceResolvable error) {
        String message = error.getDefaultMessage();
        return message == null || message.isBlank() ? "입력값을 확인해 주세요." : message;
    }
}
