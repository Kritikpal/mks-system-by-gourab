package com.dam.chat;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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
}
