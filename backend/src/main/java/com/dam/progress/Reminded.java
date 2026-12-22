package com.dam.progress;

import java.time.OffsetDateTime;

public record Reminded(int sent, OffsetDateTime remindedAt) {}
