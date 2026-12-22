package com.dam.progress;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record Rejection(@NotBlank @Size(max = 1000) String remark) {}
