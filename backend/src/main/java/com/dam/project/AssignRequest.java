package com.dam.project;

import java.util.List;

/** The full set of vendors and engineers on the project. A missing list means none. */
public record AssignRequest(List<Long> vendorIds, List<Long> engineerIds) {}
