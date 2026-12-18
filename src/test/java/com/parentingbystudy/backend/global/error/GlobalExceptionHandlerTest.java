package com.parentingbystudy.backend.global.error;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new TestController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void returnsFieldErrorsForInvalidInput() throws Exception {
        mockMvc.perform(post("/test/input")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"a\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.statusCode").value(400))
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("nickname"))
                .andExpect(jsonPath("$.fieldErrors[0].reason").value("2~16자"));
    }

    @Test
    void usesApiSpecificValidationCode() throws Exception {
        mockMvc.perform(post("/test/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"a\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("SIGNUP_INPUT_INVALID"));
    }

    @Test
    void returnsStandardErrorForMalformedJson() throws Exception {
        mockMvc.perform(post("/test/input")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("body"));
    }

    @Test
    void omitsFieldErrorsForNonValidationError() throws Exception {
        mockMvc.perform(get("/test/forbidden"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.statusCode").value(403))
                .andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    void hidesInternalErrorDetails() throws Exception {
        mockMvc.perform(get("/test/failure"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.statusCode").value(500))
                .andExpect(jsonPath("$.businessCode").value("INTERNAL_SERVER_ERROR"))
                .andExpect(jsonPath("$.message").value("서버 내부 오류가 발생했습니다."))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    void acceptsValidInput() throws Exception {
        mockMvc.perform(post("/test/input")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"아빠\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void returnsRequiredFieldError() throws Exception {
        mockMvc.perform(post("/test/input")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("nickname"))
                .andExpect(jsonPath("$.fieldErrors[0].reason").value("필수 입력값입니다."));
    }

    @Test
    void missingIdempotencyKeyUsesCommonCode() throws Exception {
        mockMvc.perform(post("/test/debug")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":20}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("Idempotency-Key"));
    }

    @Test
    void malformedIdempotencyKeyUsesCommonCode() throws Exception {
        mockMvc.perform(post("/test/debug")
                        .header("Idempotency-Key", "invalid-uuid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":20}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("Idempotency-Key"));
    }

    @Test
    void invalidDebugValueUsesSpecificCode() throws Exception {
        mockMvc.perform(post("/test/debug")
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":-1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("DEBUG_VALUE_OUT_OF_RANGE"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("value"));
    }

    @Test
    void invalidDebugValueTypeUsesSpecificCode() throws Exception {
        mockMvc.perform(post("/test/debug")
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"invalid\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("DEBUG_VALUE_OUT_OF_RANGE"));
    }

    @Test
    void chatFormatErrorUsesCommonCode() throws Exception {
        mockMvc.perform(post("/test/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("body"));
    }

    @Test
    void blankChatMessageUsesSpecificCode() throws Exception {
        mockMvc.perform(post("/test/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("CHAT_MESSAGE_INVALID"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("message"));
    }

    @Test
    void usesSpecificCodeForInvalidPathParameter() throws Exception {
        mockMvc.perform(post("/test/shop/INVALID")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("SHOP_TYPE_INVALID"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("shopType"));
    }

    @Test
    void usesCommonCodeForOtherParameters() throws Exception {
        mockMvc.perform(post("/test/shop/NORMAL")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("productId"));
    }

    @Test
    void reportsHttpParameterNameForMethodValidation() throws Exception {
        mockMvc.perform(get("/test/query").param("limit", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("limit"))
                .andExpect(jsonPath("$.fieldErrors[0].reason").value("1 이상"));
    }

    @Test
    void usesCommonCodeForIdempotencyKeyConstraint() throws Exception {
        mockMvc.perform(post("/test/header-constraint").header("Idempotency-Key", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("Idempotency-Key"));
    }

    @Test
    void returnsApiSpecificBusinessMessage() throws Exception {
        mockMvc.perform(get("/test/chat-conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.statusCode").value(409))
                .andExpect(jsonPath("$.businessCode").value("DAUGHTER_RUNAWAY"))
                .andExpect(jsonPath("$.message").value("가출 중에는 대화할 수 없습니다."))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    void returnsExplicitFieldErrorFromBusinessValidation() throws Exception {
        mockMvc.perform(get("/test/business-validation"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("ANSWER_INVALID"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("answer"))
                .andExpect(jsonPath("$.fieldErrors[0].reason").value("Boolean이어야 합니다."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/test/bad-password", "/test/unknown-user", "/test/business-credentials"})
    void loginFailureDoesNotRevealWhichCredentialIsWrong(String path) throws Exception {
        mockMvc.perform(get(path))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("INVALID_CREDENTIALS"))
                .andExpect(jsonPath("$.message").value("아이디 또는 비밀번호가 일치하지 않습니다"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    void hidesCustomInternalErrorMessage() throws Exception {
        mockMvc.perform(get("/test/business-failure"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.businessCode").value("INTERNAL_SERVER_ERROR"))
                .andExpect(jsonPath("$.message").value("서버 내부 오류가 발생했습니다."))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @RestController
    static class TestController {
        @PostMapping("/test/input")
        void input(@Valid @RequestBody Input request) {
        }

        @GlobalExceptionHandler.ValidationCode(ErrorCode.SIGNUP_INPUT_INVALID)
        @PostMapping("/test/signup")
        void signup(@Valid @RequestBody Input request) {
        }

        @GlobalExceptionHandler.ValidationCode(ErrorCode.DEBUG_VALUE_OUT_OF_RANGE)
        @PostMapping("/test/debug")
        void debug(@RequestHeader("Idempotency-Key") UUID key, @Valid @RequestBody DebugInput request) {
        }

        @GlobalExceptionHandler.ValidationCode(value = ErrorCode.CHAT_MESSAGE_INVALID, includeBindingErrors = false)
        @PostMapping("/test/chat")
        void chat(@Valid @RequestBody ChatInput request) {
        }

        @PostMapping("/test/shop/{shopType}")
        void shop(@GlobalExceptionHandler.ValidationCode(ErrorCode.SHOP_TYPE_INVALID)
                  @PathVariable("shopType") ShopType type, @Valid @RequestBody PurchaseInput request) {
        }

        @GetMapping("/test/query")
        void query(@RequestParam("limit") @Min(value = 1, message = "1 이상") int pageSize) {
        }

        @GlobalExceptionHandler.ValidationCode(ErrorCode.DEBUG_VALUE_OUT_OF_RANGE)
        @PostMapping("/test/header-constraint")
        void headerConstraint(@RequestHeader("Idempotency-Key") @NotBlank String requestKey) {
        }

        @GetMapping("/test/chat-conflict")
        void chatConflict() {
            throw new BusinessException(ErrorCode.DAUGHTER_RUNAWAY,
                    "가출 중에는 대화할 수 없습니다.", null);
        }

        @GetMapping("/test/business-validation")
        void businessValidation() {
            throw new BusinessException(ErrorCode.ANSWER_INVALID,
                    List.of(new ErrorResponse.FieldError("answer", "Boolean이어야 합니다.")));
        }

        @GetMapping("/test/bad-password")
        void badPassword() {
            throw new BadCredentialsException("비밀번호가 틀렸습니다.");
        }

        @GetMapping("/test/unknown-user")
        void unknownUser() {
            throw new UsernameNotFoundException("존재하지 않는 이메일입니다.");
        }

        @GetMapping("/test/business-credentials")
        void businessCredentials() {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS, "비밀번호가 틀렸습니다.", null);
        }

        @GetMapping("/test/business-failure")
        void businessFailure() {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR, "내부 DB 오류 상세", null);
        }

        @GetMapping("/test/forbidden")
        void forbidden() {
            throw new BusinessException(ErrorCode.GAME_ACCESS_DENIED);
        }

        @GetMapping("/test/failure")
        void failure() {
            throw new IllegalStateException("내부 오류 상세");
        }
    }

    record Input(@NotBlank(message = "필수 입력값입니다.")
                 @Size(min = 2, max = 16, message = "2~16자") String nickname) {
    }

    record DebugInput(@NotNull @Min(0) Integer value) {
    }

    record ChatInput(@NotBlank String message) {
    }

    record PurchaseInput(@NotNull Long productId) {
    }

    enum ShopType {
        NORMAL
    }
}
