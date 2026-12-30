package com.dam.chat;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** The admin assistant. ADMIN only (SecurityConfig). */
@RestController
@RequestMapping("/api/admin/chat")
public class ChatController {

    private final ChatService chat;

    ChatController(ChatService chat) {
        this.chat = chat;
    }

    @PostMapping
    ChatReply chat(@Valid @RequestBody ChatRequest request) {
        return chat.reply(request);
    }

    /** The same answer as server-sent events: status, text, then done (or error). */
    @PostMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter stream(@Valid @RequestBody ChatRequest request) {
        return chat.stream(request);
    }
}
