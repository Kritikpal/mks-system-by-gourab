package com.dam.chat;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/** history holds the earlier turns, oldest first; role "assistant" for the bot, anything else is the admin. */
public record ChatRequest(@NotBlank @Size(max = 2000) String message, @Size(max = 20) List<@Valid Turn> history) {

    public record Turn(@NotBlank String role, @NotBlank @Size(max = 4000) String text) {}
}
