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
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.TokenStream;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Read-only question answering over project data. Stateless: the screen sends the earlier turns. */
@Service
class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    interface Assistant {
        String chat(String message);
    }

    interface StreamingAssistant {
        TokenStream chat(String message);
    }

    /** Longest one streamed answer may take: several lookups, each a model call of up to 60 seconds. */
    private static final Duration STREAM_TIMEOUT = Duration.ofMinutes(3);
    private static final String LOOKING_UP = "Looking up data";
    /** What the screen shows while each tool runs. */
    private static final Map<String, String> STATUS = Map.of(
            "listProjects", "Looking up projects",
            "getProject", "Reading the project",
            "findTasks", "Searching tasks",
            "listDelayedTasks", "Checking delayed tasks",
            "listPendingProgress", "Checking pending approvals",
            "listProgressReports", "Reading progress reports",
            "vendorPerformance", "Checking vendor performance",
            "exportProject", "Preparing the workbook",
            "exportData", "Preparing the Excel sheet");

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
    private final Optional<StreamingChatModel> streamingModel;
    private final ProjectService projects;
    private final TaskService tasks;
    private final ProgressRepository progress;
    private final ReportRepository reports;
    private final SettingsRepository settings;
    private final DataExport exports;
    private final ObjectMapper json;

    ChatService(Optional<ChatModel> model, Optional<StreamingChatModel> streamingModel, ProjectService projects, TaskService tasks, ProgressRepository progress,
            ReportRepository reports, SettingsRepository settings, DataExport exports, ObjectMapper json) {
        this.model = model;
        this.streamingModel = streamingModel;
        this.projects = projects;
        this.tasks = tasks;
        this.progress = progress;
        this.reports = reports;
        this.settings = settings;
        this.exports = exports;
        this.json = json;
    }

    ChatReply reply(ChatRequest request) {
        ChatModel chatModel = model.orElseThrow(ChatService::notSetUp);
        ChatTools tools = tools();
        Assistant assistant = AiServices.builder(Assistant.class)
                .chatModel(chatModel)
                .chatMemory(memory(request))
                .systemMessageProvider(id -> INSTRUCTIONS.formatted(LocalDate.now()))
                .tools(tools)
                .build();
        return new ChatReply(assistant.chat(request.message()), tools.blocks());
    }

    /**
     * The same answer as events: "status" while a tool runs, "text" for each piece of the reply, then "done" with
     * the whole reply and its blocks, or "error". Text sent before a status is the model thinking aloud; the screen
     * drops it. Failures after the first event cannot change the HTTP status, so they are events too.
     */
    SseEmitter stream(ChatRequest request) {
        StreamingChatModel chatModel = streamingModel.orElseThrow(ChatService::notSetUp);
        ChatTools tools = tools();
        StreamingAssistant assistant = AiServices.builder(StreamingAssistant.class)
                .streamingChatModel(chatModel)
                .chatMemory(memory(request))
                .systemMessageProvider(id -> INSTRUCTIONS.formatted(LocalDate.now()))
                .tools(tools)
                .build();
        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT.toMillis());
        assistant.chat(request.message())
                .beforeToolExecution(before -> send(emitter, "status",
                        STATUS.getOrDefault(before.request().name(), LOOKING_UP)))
                .onPartialResponseWithContext((partial, context) -> {
                    if (!send(emitter, "text", partial.text())) {
                        // The admin closed the chat: stop paying for an answer nobody reads.
                        context.streamingHandle().cancel();
                    }
                })
                .onCompleteResponse(response -> {
                    send(emitter, "done", new ChatReply(response.aiMessage().text(), tools.blocks()));
                    emitter.complete();
                })
                .onError(failure -> {
                    log.warn("chat-stream failed", failure);
                    send(emitter, "error", Map.of("message", "The assistant could not answer. Please try again."));
                    emitter.complete();
                })
                .start();
        return emitter;
    }

    /** Sends one event as JSON (so spaces and line breaks in text survive). False when the browser has gone. */
    private boolean send(SseEmitter emitter, String event, Object data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(json.writeValueAsString(data)));
            return true;
        } catch (IOException | IllegalStateException gone) {
            return false;
        }
    }

    private static ApiException notSetUp() {
        return ApiException.unavailable("The assistant is not set up: set ANTHROPIC_API_KEY on the server");
    }

    private ChatTools tools() {
        return new ChatTools(projects, tasks, progress, reports, settings, exports, json);
    }

    private static MessageWindowChatMemory memory(ChatRequest request) {
        MessageWindowChatMemory memory = MessageWindowChatMemory.withMaxMessages(30);
        if (request.history() != null) {
            request.history().forEach(turn -> memory.add(
                    "assistant".equals(turn.role()) ? AiMessage.from(turn.text()) : UserMessage.from(turn.text())));
        }
        log.info("chat-history messages={}", memory.messages().size());
        return memory;
    }
}
