package com.dam.notification;

import jakarta.validation.constraints.Size;

public record DelayReminder(@Size(max = 500) String note) {}
