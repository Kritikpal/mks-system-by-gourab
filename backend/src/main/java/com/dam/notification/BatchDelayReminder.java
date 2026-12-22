package com.dam.notification;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

public record BatchDelayReminder(@NotEmpty List<Long> taskIds, @Size(max = 500) String note) {}
