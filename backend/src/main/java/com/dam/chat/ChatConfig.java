package com.dam.chat;

import dev.langchain4j.model.anthropic.AnthropicChatModel;
import dev.langchain4j.model.anthropic.AnthropicStreamingChatModel;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The Claude chat model. It exists only when ANTHROPIC_API_KEY is set; without it the chat endpoint answers 503.
 */
@Configuration
class ChatConfig {

    @Bean
    @ConditionalOnExpression("!'${app.chat.api-key:}'.isBlank()")
    ChatModel chatModel(@Value("${app.chat.api-key}") String apiKey, @Value("${app.chat.model}") String model) {
        return AnthropicChatModel.builder().apiKey(apiKey).modelName(model).maxTokens(1024)
                .timeout(Duration.ofSeconds(60)).listeners(new ChatUsageLog()).build();
    }

    /** The same model, answering piece by piece for the streaming endpoint. */
    @Bean
    @ConditionalOnExpression("!'${app.chat.api-key:}'.isBlank()")
    StreamingChatModel streamingChatModel(@Value("${app.chat.api-key}") String apiKey,
            @Value("${app.chat.model}") String model) {
        return AnthropicStreamingChatModel.builder().apiKey(apiKey).modelName(model).maxTokens(1024)
                .timeout(Duration.ofSeconds(60)).listeners(new ChatUsageLog()).build();
    }
}
