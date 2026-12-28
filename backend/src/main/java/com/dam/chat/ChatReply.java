package com.dam.chat;

import java.util.List;

/** The assistant's short answer, and the data it looked up for the screen to draw under it. */
public record ChatReply(String reply, List<Block> blocks) {

    /**
     * One lookup. type says how to draw data: projects, project, tasks, delayedTasks, pending, reports or vendors.
     */
    public record Block(String type, Object data) {}
}
