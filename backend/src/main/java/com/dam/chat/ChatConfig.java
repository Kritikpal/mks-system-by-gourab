package com.dam.chat;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Groq serves an OpenAI-compatible API, so the OpenAI client is pointed at it. The chat model exists only when GROQ_API_KEY is set; without it the chat endpoint answers 503. */
@Configuration
class ChatConfig {

    @Bean
    @ConditionalOnExpression("!'${app.chat.api-key:}'.isBlank()")
    ChatModel chatModel(@Value("${app.chat.api-key}") String apiKey, @Value("${app.chat.model}") String model) {
        return OpenAiChatModel.builder().baseUrl("https://api.groq.com/openai/v1").apiKey(apiKey).modelName(model).maxTokens(1024)
                .timeout(Duration.ofSeconds(60)).build();
    }
}
