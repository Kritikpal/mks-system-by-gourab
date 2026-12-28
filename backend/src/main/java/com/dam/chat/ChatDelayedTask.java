package com.dam.chat;

import com.dam.task.DelayedTask;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** An overdue task with only the fields the chat needs to answer questions about delays. */
record ChatDelayedTask(long id, String wbs, String name, String status, String vendor, String engineer,
        LocalDateTime finish, BigDecimal percentComplete, long daysLate) {

    static ChatDelayedTask from(DelayedTask late) {
        var task = late.task();
        return new ChatDelayedTask(task.id(), task.wbs(), task.name(), task.status(), task.assigneeName(),
                task.engineerName(), task.finish(), task.percentComplete(), late.delayDays());
    }
}
