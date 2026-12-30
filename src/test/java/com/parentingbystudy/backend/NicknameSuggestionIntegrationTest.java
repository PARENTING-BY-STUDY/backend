package com.parentingbystudy.backend;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=auth-api-002-nickname-test-secret-32bytes")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(statements = "TRUNCATE TABLE tbl_member RESTART IDENTITY CASCADE")
class NicknameSuggestionIntegrationTest {

    private static final String PATH = "/v1/auth/nickname-suggestions";

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;

    @Test
    void offersDifferentValidNicknamesWithoutAuthentication() throws Exception {
        assertThat(getSuggestions()).hasSize(2).doesNotHaveDuplicates()
                .allSatisfy(nickname -> {
                    assertThat(nickname.length()).isBetween(2, 16);
                    assertThat(nickname).isEqualTo(nickname.strip()).isNotBlank();
                });
    }

    @Test
    void suggestedNicknamesCanBeRegisteredAndAreThenExcluded() throws Exception {
        List<String> taken = getSuggestions();
        for (String nickname : taken) {
            mvc.perform(post("/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
                            .content(mapper.writeValueAsString(Map.of(
                                    "email", UUID.randomUUID() + "@example.test",
                                    "password", "Abcd1234!",
                                    "nickname", nickname,
                                    "termsAgreed", true,
                                    "privacyAgreed", true))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.nickname").value(nickname));
        }

        assertThat(getSuggestions()).hasSize(2).doesNotHaveDuplicates().doesNotContainAnyElementsOf(taken);
    }

    private List<String> getSuggestions() throws Exception {
        var response = mvc.perform(get(PATH)).andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestions").isArray())
                .andReturn().getResponse();
        return mapper.readTree(response.getContentAsString()).get("suggestions").valueStream()
                .map(node -> node.stringValue())
                .toList();
    }
}
