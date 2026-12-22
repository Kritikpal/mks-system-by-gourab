package com.dam;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Runs against the configured PostgreSQL database. */
@SpringBootTest
@AutoConfigureMockMvc
class AuthApiTest {

    @Autowired MockMvc mvc;
    @Value("${app.admin.email}") String email;
    @Value("${app.admin.password}") String password;

    private MockHttpServletRequestBuilder login(String username, String pass) {
        return post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, pass));
    }

    @Test
    void adminLogsInAndReadsOwnProfile() throws Exception {
        String body = mvc.perform(login(email, password)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(body, "$.token");

        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void servesApiDocsWithoutToken() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.bearer.scheme").value("bearer"))
                .andExpect(jsonPath("$.paths['/api/admin/projects/{projectId}/tasks'].post").exists())
                .andExpect(jsonPath("$.components.schemas.Task.properties.percentComplete").exists())
                .andExpect(content().string(not(containsString("additionalProperties"))));
    }

    @Test
    void rejectsBadCredentialsAndMissingToken() throws Exception {
        mvc.perform(login(email, "wrong")).andExpect(status().isUnauthorized());
        mvc.perform(login("nobody@example.com", password)).andExpect(status().isUnauthorized());
        mvc.perform(login("", "")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer junk")).andExpect(status().isUnauthorized());
    }
}
