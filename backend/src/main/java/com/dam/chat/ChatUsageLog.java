package com.dam.chat;

import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.chat.listener.ChatModelResponseContext;
import dev.langchain4j.model.output.TokenUsage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Logs the token counts the model API reports for each call. Counts only; the question and answer are not logged. */
class ChatUsageLog implements ChatModelListener {

    private static final Logger log = LoggerFactory.getLogger(ChatUsageLog.class);

    @Override
    public void onResponse(ChatModelResponseContext context) {
        TokenUsage usage = context.chatResponse().tokenUsage();
        if (usage == null) {
            log.info("chat-usage input=unknown output=unknown");
            return;
        }
        log.info("chat-usage input={} output={}", usage.inputTokenCount(), usage.outputTokenCount());
    }
}
