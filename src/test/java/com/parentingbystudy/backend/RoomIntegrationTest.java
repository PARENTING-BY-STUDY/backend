package com.parentingbystudy.backend;

import com.parentingbystudy.backend.auth.service.SessionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt.secret=shp-api-006-room-test-secret-32bytes")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql("/auth007-data.sql")
class RoomIntegrationTest {

    private static final String PATH = "/v1/games/{gameId}/room";

    @Autowired private MockMvc mvc;
    @Autowired private SessionService sessions;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void returnsAllSixSlotsWithExplicitNullsInAnEmptyRoom() throws Exception {
        String token = sessions.issue(1L);

        room(11, token).andExpect(status().isOk()).andExpect(content().json("""
                {
                  "slots": [
                    {"slot":"WINDOW","furnitureId":null},
                    {"slot":"DESK","furnitureId":null},
                    {"slot":"WALL","furnitureId":null},
                    {"slot":"FLOOR","furnitureId":null},
                    {"slot":"BEDSIDE","furnitureId":null},
                    {"slot":"SHELF","furnitureId":null}
                  ]
                }
                """, JsonCompareMode.STRICT));
    }

    @Test
    void sharesPlacementsAcrossOwnedGamesAndExcludesAnotherMembersFurniture() throws Exception {
        int windowItem = placeFurniture(1L, "WINDOW");
        int shelfItem = placeFurniture(1L, "SHELF");
        placeFurniture(2L, "DESK");
        jdbc.update("""
                INSERT INTO tbl_daughter (daughter_id, member_id, daughter_name, birth_month, birth_day, lifecycle_state)
                VALUES (33, 1, '이전딸', 1, 1, 'ENDED')
                """);
        String token = sessions.issue(1L);
        String expected = """
                {
                  "slots": [
                    {"slot":"WINDOW","furnitureId":"%d"},
                    {"slot":"DESK","furnitureId":null},
                    {"slot":"WALL","furnitureId":null},
                    {"slot":"FLOOR","furnitureId":null},
                    {"slot":"BEDSIDE","furnitureId":null},
                    {"slot":"SHELF","furnitureId":"%d"}
                  ]
                }
                """.formatted(windowItem, shelfItem);

        room(11, token).andExpect(status().isOk()).andExpect(content().json(expected, JsonCompareMode.STRICT));
        room(33, token).andExpect(status().isOk()).andExpect(content().json(expected, JsonCompareMode.STRICT));
    }

    @Test
    void rejectsForeignAndUnknownGames() throws Exception {
        String token = sessions.issue(1L);

        room(22, token).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.businessCode").value("GAME_ACCESS_DENIED"));
        room(999, token).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.businessCode").value("GAME_NOT_FOUND"));
    }

    @Test
    void usesCommonAuthenticationErrors() throws Exception {
        mvc.perform(get(PATH, 11)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTHENTICATION_REQUIRED"));
        room(11, "invalid-token").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.businessCode").value("AUTH_TOKEN_INVALID"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "9223372036854775808"})
    void rejectsMalformedGameIds(String gameId) throws Exception {
        room(gameId, sessions.issue(1L)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.businessCode").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("gameId"));
    }

    private int placeFurniture(long memberId, String slot) {
        String itemCode = "ROOM_TEST_" + UUID.randomUUID().toString().substring(0, 8);
        int itemId = jdbc.queryForObject("""
                INSERT INTO tbl_item (item_code, item_name, category_code)
                VALUES (?, '테스트 가구', 'FURNITURE')
                RETURNING item_id
                """, Integer.class, itemCode);
        jdbc.update("INSERT INTO tbl_inventory (member_id, item_id, quantity) VALUES (?, ?, 1)", memberId, itemId);
        jdbc.update("INSERT INTO tbl_room_placement (member_id, spot_code, item_id) VALUES (?, ?, ?)",
                memberId, slot, itemId);
        return itemId;
    }

    private ResultActions room(Object gameId, String token) throws Exception {
        return mvc.perform(get(PATH, gameId).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }
}
