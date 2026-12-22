package com.dam.project;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

/** The finish date is not typed: it is the latest task finish. A null status keeps the current one (PLANNING for a new project). */
public record ProjectRequest(@NotBlank @Size(max = 200) String title, LocalDateTime startDate,
        @Pattern(regexp = "PLANNING|ACTIVE|ON_HOLD|COMPLETED") String status) {}
