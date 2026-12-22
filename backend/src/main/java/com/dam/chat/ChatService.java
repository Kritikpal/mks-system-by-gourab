package com.dam.chat;

import com.dam.common.ApiException;
import com.dam.progress.ProgressRepository;
import com.dam.project.ProjectService;
import com.dam.task.TaskService;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.AiServices;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Read-only question answering over project data. Stateless: the screen sends the earlier turns. */
@Service
class ChatService {

    interface Assistant {
        String chat(String message);
    }

    private static final String INSTRUCTIONS = """
            You answer questions for the administrator of a dam-construction project tracker.
            Use the tools for every fact about projects, tasks, delays and progress; never guess or invent data.
            You can only read. If asked to change something, say it must be done in the app screens.
            Be brief. Reply in plain text with no markdown (no tables, bold or headings); use short lines. Dates are calendar days. Today is %s.""";

    private final Optional<ChatModel> model;
    private final ProjectService projects;
    private final TaskService tasks;
    private final ProgressRepository progress;
    private final ObjectMapper json;

    ChatService(Optional<ChatModel> model, ProjectService projects, TaskService tasks, ProgressRepository progress,
            ObjectMapper json) {
        this.model = model;
        this.projects = projects;
        this.tasks = tasks;
        this.progress = progress;
        this.json = json;
    }

    ChatReply reply(ChatRequest request) {
        ChatModel chatModel = model.orElseThrow(
                () -> ApiException.unavailable("The assistant is not set up: set GROQ_API_KEY on the server"));
        MessageWindowChatMemory memory = MessageWindowChatMemory.withMaxMessages(30);
        if (request.history() != null) {
            request.history().forEach(turn -> memory.add(
                    "assistant".equals(turn.role()) ? AiMessage.from(turn.text()) : UserMessage.from(turn.text())));
        }
        Assistant assistant = AiServices.builder(Assistant.class)
                .chatModel(chatModel)
                .chatMemory(memory)
                .systemMessageProvider(id -> INSTRUCTIONS.formatted(LocalDate.now()))
                .tools(new ChatTools(projects, tasks, progress, json))
                .build();
        return new ChatReply(assistant.chat(request.message()));
    }
}
