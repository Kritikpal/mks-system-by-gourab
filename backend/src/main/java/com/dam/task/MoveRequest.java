package com.dam.task;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

public record MoveRequest(Long parentId, @NotNull @DecimalMin("0") Integer position) {}
