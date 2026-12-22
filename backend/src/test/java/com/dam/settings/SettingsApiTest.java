package com.dam.settings;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/** Runs against the configured database; every change is rolled back. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SettingsApiTest {

    private static final String VALID = """
            {"emailEnabled":false,"delayAfterDays":2,"notifyVendor":true,"notifyEngineers":false,"notifyAdmins":true,
             "repeatEveryDays":4,"maxAlertsPerTask":6,"sendTime":"08:30"}""";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired PasswordEncoder passwords;

    private String logIn(String name, String role) throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        db.update("INSERT INTO app_user (name, email, password_hash, role) VALUES (?, ?, ?, ?)",
                name, email, passwords.encode("secret-pass"), role);
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"secret-pass\"}".formatted(email)))
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.token");
    }

    private ResultActions save(String token, String body) throws Exception {
        return mvc.perform(put("/api/admin/settings").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void adminSavesSettingsAndSeesWhoChangedThem() throws Exception {
        String admin = logIn("Anand", "ADMIN");
        save(admin, VALID).andExpect(status().isOk()).andExpect(jsonPath("$.updatedBy").value("Anand"));
        mvc.perform(get("/api/admin/settings").header("Authorization", admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.emailEnabled").value(false)).andExpect(jsonPath("$.delayAfterDays").value(2))
                .andExpect(jsonPath("$.notifyVendor").value(true)).andExpect(jsonPath("$.notifyEngineers").value(false))
                .andExpect(jsonPath("$.notifyAdmins").value(true)).andExpect(jsonPath("$.repeatEveryDays").value(4))
                .andExpect(jsonPath("$.maxAlertsPerTask").value(6)).andExpect(jsonPath("$.sendTime").value("08:30"))
                .andExpect(jsonPath("$.updatedAt").exists());
    }

    @Test
    void wrongOrMissingValuesAndOtherRolesAreRefused() throws Exception {
        String admin = logIn("Anand", "ADMIN");
        for (String[] change : new String[][] {{"\"delayAfterDays\":2", "\"delayAfterDays\":-1"},
                {"\"repeatEveryDays\":4", "\"repeatEveryDays\":0"}, {"\"maxAlertsPerTask\":6", "\"maxAlertsPerTask\":0"},
                {"\"sendTime\":\"08:30\"", "\"sendTime\":\"25:00\""}, {"\"emailEnabled\":false,", ""}}) {
            save(admin, VALID.replace(change[0], change[1])).andExpect(status().isBadRequest());
        }
        save(logIn("V", "VENDOR"), VALID).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/settings")).andExpect(status().isUnauthorized());
    }
}
