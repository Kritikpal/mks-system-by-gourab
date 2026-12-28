package com.dam.chat;

import com.dam.task.DelayedTask;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** An overdue task with only the fields the chat needs to answer questions about delays and link to the task. */
record ChatDelayedTask(long id, long projectId, String wbs, String name, String status, String vendor,
        String engineer, LocalDateTime finish, BigDecimal percentComplete, long daysLate, boolean pendingRequest) {

    static ChatDelayedTask from(DelayedTask late, long projectId) {
        var task = late.task();
        return new ChatDelayedTask(task.id(), projectId, task.wbs(), task.name(), task.status(), task.assigneeName(),
                task.engineerName(), task.finish(), task.percentComplete(), late.delayDays(),
                late.pendingRequest() != null);
    }
}
