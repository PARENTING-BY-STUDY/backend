package com.parentingbystudy.backend.global.security;

import com.parentingbystudy.backend.global.idempotency.IdempotencyService;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class ResourceAccessConfig implements WebMvcConfigurer {

    private final ResourceAccessService accessService;
    private final IdempotencyService idempotencyService;

    public ResourceAccessConfig(ResourceAccessService accessService, IdempotencyService idempotencyService) {
        this.accessService = accessService;
        this.idempotencyService = idempotencyService;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new ResourceAccessInterceptor(accessService, idempotencyService))
                .addPathPatterns("/v1/**");
    }
}
