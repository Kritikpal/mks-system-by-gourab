package com.dam.task;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * A task a person is assigned to, as the admin chat shows it: the project, who holds it, and its dates.
 * totalQty is the task's quantity with its unit in one text field, such as "4500 Cum"; blank when it has no quantity.
 */
public record PersonTask(long id, long projectId, String projectTitle, String wbs, String name, String vendorName, String engineerName,
        LocalDateTime start, LocalDateTime finish, String status, BigDecimal percentComplete,
        @JsonProperty("total_qty") String totalQty) {}
