package com.dam.progress;

import jakarta.validation.constraints.Size;

public record Approval(@Size(max = 1000) String remark) {}
