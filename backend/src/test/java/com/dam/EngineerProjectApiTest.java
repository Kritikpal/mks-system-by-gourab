package com.dam;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/** Runs against the configured database; every change is rolled back. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class EngineerProjectApiTest {

    @Autowired MockMvc mvc;
    @Value("${app.admin.email}") String adminEmail;
    @Value("${app.admin.password}") String adminPassword;

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private String logIn(String username, String password) throws Exception {
        String body = mvc.perform(json(post("/api/auth/login"),
                        "{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.token");
    }

    @Test
    void adminCreatesProjectAndMapsEngineer() throws Exception {
        String admin = logIn(adminEmail, adminPassword);

        String project = mvc.perform(json(post("/api/admin/projects"), "{\"title\":\" Dam A \"}")
                        .header("Authorization", admin))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Dam A"))
                .andReturn().getResponse().getContentAsString();
        int projectId = JsonPath.read(project, "$.id");
        mvc.perform(json(post("/api/admin/projects"), "{\"title\":\"\"}").header("Authorization", admin))
                .andExpect(status().isBadRequest());

        String email = UUID.randomUUID() + "@example.com";
        String password = UUID.randomUUID().toString();
        String body = mvc.perform(json(post("/api/admin/engineers"),
                        "{\"name\":\"Eng\",\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password))
                        .header("Authorization", admin))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        int engineerId = JsonPath.read(body, "$.id");

        mvc.perform(json(put("/api/admin/projects/" + projectId + "/assignments"),
                        "{\"engineerIds\":[%d]}".formatted(engineerId)).header("Authorization", admin))
                .andExpect(status().isOk());
        mvc.perform(get("/api/admin/engineers/" + engineerId).header("Authorization", admin))
                .andExpect(jsonPath("$.projects.length()").value(1));

        // Engineers and vendors are separate lists, and each id only works under its own path.
        mvc.perform(get("/api/admin/vendors/" + engineerId).header("Authorization", admin))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/admin/engineers").header("Authorization", admin))
                .andExpect(jsonPath("$[?(@.id==" + engineerId + ")]").isNotEmpty());

        mvc.perform(get("/api/auth/me").header("Authorization", logIn(email, password)))
                .andExpect(jsonPath("$.role").value("ENGINEER"));
        mvc.perform(get("/api/admin/projects").header("Authorization", logIn(email, password)))
                .andExpect(status().isForbidden());
    }
}
