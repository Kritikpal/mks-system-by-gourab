package com.dam.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** The streaming chat endpoint, with a scripted model in place of Claude: one tool call, then a two-piece answer. */
@SpringBootTest(properties = "app.chat.api-key=")
@AutoConfigureMockMvc
class ChatStreamApiTest {

    @TestConfiguration
    static class ScriptedModel {

        @Bean
        StreamingChatModel streamingChatModel() {
            return new StreamingChatModel() {
                @Override
                public void doChat(ChatRequest request, StreamingChatResponseHandler handler) {
                    boolean looked = request.messages().stream().anyMatch(ToolExecutionResultMessage.class::isInstance);
                    if (!looked) {
                        handler.onPartialResponse("Let me check.");
                        handler.onCompleteResponse(ChatResponse.builder().aiMessage(AiMessage.from("Let me check.",
                                java.util.List.of(ToolExecutionRequest.builder().id("1").name("listProjects")
                                        .arguments("{}").build()))).build());
                        return;
                    }
                    handler.onPartialResponse("All on ");
                    handler.onPartialResponse("track.");
                    handler.onCompleteResponse(ChatResponse.builder().aiMessage(AiMessage.from("All on track.")).build());
                }
            };
        }
    }

    @Autowired MockMvc mvc;
    @Value("${app.admin.email}") String adminEmail;
    @Value("${app.admin.password}") String adminPassword;

    private String login() throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(adminEmail, adminPassword)))
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.token");
    }

    @Test
    void streamsStatusThenTextThenTheWholeReply() throws Exception {
        MvcResult started = mvc.perform(post("/api/admin/chat/stream").header("Authorization", login())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"How are we doing?\"}"))
                .andExpect(request().asyncStarted()).andReturn();
        String events = mvc.perform(asyncDispatch(started)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        int status = events.indexOf("event:status\ndata:\"Looking up projects\"");
        int first = events.indexOf("event:text\ndata:\"All on \"");
        int done = events.indexOf("event:done\ndata:{\"reply\":\"All on track.\"");
        assertTrue(status >= 0 && status < first && first < done, events);
        assertTrue(events.indexOf("event:text\ndata:\"Let me check.\"") < status, events);
        assertEquals(-1, events.indexOf("event:error"), events);
    }

    @Test
    void needsAnAdminAndAValidQuestion() throws Exception {
        mvc.perform(post("/api/admin/chat/stream").contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"hi\"}")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/admin/chat/stream").header("Authorization", login())
                .contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"\"}")).andExpect(status().isBadRequest());
    }
}
