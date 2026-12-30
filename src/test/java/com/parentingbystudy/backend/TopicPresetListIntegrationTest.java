package com.parentingbystudy.backend;

import com.parentingbystudy.backend.auth.service.SessionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=doc-api-010-topic-preset-test-secret-32bytes")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql("/auth007-data.sql")
class TopicPresetListIntegrationTest {

    private static final String PATH = "/v1/presets";

    private final MockMvc mvc;
    private final SessionService sessions;
    private final JdbcTemplate jdbc;

    @Autowired
    TopicPresetListIntegrationTest(MockMvc mvc, SessionService sessions, JdbcTemplate jdbc) {
        this.mvc = mvc;
        this.sessions = sessions;
        this.jdbc = jdbc;
    }

    @Test
    void returnsTheSameCatalogForAllMembers() throws Exception {
        jdbc.update("""
                INSERT INTO tbl_source_preset (preset_id, source_id, preset_name)
                VALUES (22, 12, '인덱스 기초'), (11, 11, '관계형 데이터베이스 기초')
                """);
        String expected = """
                {
                  "presets": [
                    {"presetId":"11","title":"관계형 데이터베이스 기초"},
                    {"presetId":"22","title":"인덱스 기초"}
                  ]
                }
                """;

        getPresets(sessions.issue(1L))
                .andExpect(status().isOk())
                .andExpect(content().json(expected, JsonCompareMode.STRICT));
        getPresets(sessions.issue(2L))
                .andExpect(status().isOk())
                .andExpect(content().json(expected, JsonCompareMode.STRICT));
    }

    @Test
    void returnsAnEmptyListWhenNoPresetsAreRegistered() throws Exception {
        getPresets(sessions.issue(1L))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"presets":[]}
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void usesCommonAuthenticationErrors() throws Exception {
        mvc.perform(get(PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));
        getPresets("invalid-token")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTH_TOKEN_INVALID"));

        String oldToken = sessions.issue(1L);
        String currentToken = sessions.issue(1L);
        getPresets(oldToken)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("SESSION_REPLACED"));

        sessions.logout(currentToken);
        getPresets(currentToken)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTH_TOKEN_EXPIRED"));
    }

    private ResultActions getPresets(String token) throws Exception {
        return mvc.perform(get(PATH).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }
}
