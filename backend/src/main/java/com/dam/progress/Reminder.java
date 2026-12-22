package com.dam.progress;

import jakarta.validation.constraints.Size;

public record Reminder(@Size(max = 500) String note) {}
