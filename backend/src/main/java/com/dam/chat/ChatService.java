package com.dam.chat;

import com.dam.common.ApiException;
import com.dam.export.DataExport;
import com.dam.progress.ProgressRepository;
import com.dam.project.ProjectService;
import com.dam.report.ReportRepository;
import com.dam.settings.SettingsRepository;
import com.dam.task.TaskService;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.AiServices;
import java.time.LocalDate;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Read-only question answering over project data. Stateless: the screen sends the earlier turns. */
@Service
class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    interface Assistant {
        String chat(String message);
    }

    private static final String INSTRUCTIONS = """
            You answer questions for the administrator of a dam-construction project tracker.
            Use the tools for every fact about projects, tasks, delays and progress; never guess or invent data.
            You can only read. If asked to change something, say it must be done in the app screens.
            The screen draws every project, task, report and vendor you look up as cards under your reply, so never
            list or repeat those rows. Reply with the takeaway only, in one or two short sentences: the count, the
            worst or most urgent item, and what needs attention. A question about a single fact gets that fact.
            To answer about one project, look it up with getProject rather than reading it from the project list.
            When asked for a file, an Excel sheet, an export or a download, call exportProject for a whole project
            or exportData for a filtered list. The screen then shows a download button, so say in one sentence what
            the file holds and do not look the rows up as well. You cannot attach or send files any other way.
            If a lookup finds nothing, say so. Write statuses in ordinary words (delayed, not DELAYED). Plain text only, no markdown. Dates are calendar days.
            Today is %s.
            """;

    private final Optional<ChatModel> model;
    private final ProjectService projects;
    private final TaskService tasks;
    private final ProgressRepository progress;
    private final ReportRepository reports;
    private final SettingsRepository settings;
    private final DataExport exports;
    private final ObjectMapper json;

    ChatService(Optional<ChatModel> model, ProjectService projects, TaskService tasks, ProgressRepository progress,
            ReportRepository reports, SettingsRepository settings, DataExport exports, ObjectMapper json) {
        this.model = model;
        this.projects = projects;
        this.tasks = tasks;
        this.progress = progress;
        this.reports = reports;
        this.settings = settings;
        this.exports = exports;
        this.json = json;
    }

    ChatReply reply(ChatRequest request) {
        ChatModel chatModel = model.orElseThrow(
                () -> ApiException.unavailable("The assistant is not set up: set ANTHROPIC_API_KEY on the server"));
        MessageWindowChatMemory memory = MessageWindowChatMemory.withMaxMessages(30);
        if (request.history() != null) {
            request.history().forEach(turn -> memory.add(
                    "assistant".equals(turn.role()) ? AiMessage.from(turn.text()) : UserMessage.from(turn.text())));
        }
        log.info("chat-history messages={}", memory.messages().size());
        ChatTools tools = new ChatTools(projects, tasks, progress, reports, settings, exports, json);
        Assistant assistant = AiServices.builder(Assistant.class)
                .chatModel(chatModel)
                .chatMemory(memory)
                .systemMessageProvider(id -> INSTRUCTIONS.formatted(LocalDate.now()))
                .tools(tools)
                .build();
        return new ChatReply(assistant.chat(request.message()), tools.blocks());
    }
}
