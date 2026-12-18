package com.parentingbystudy.backend;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "app.jwt.secret=auth-api-007-context-test-secret-32bytes")
class BackendApplicationTests {

    @Test
    void contextLoads() {
    }

}
