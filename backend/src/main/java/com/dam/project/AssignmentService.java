package com.dam.project;

import com.dam.account.AccountRepository;
import com.dam.common.ApiException;
import com.dam.common.IndiaTime;
import com.dam.settings.SettingsRepository;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Who works on a project: the vendors and engineers mapped to it. */
@Service
class AssignmentService {

    private final ProjectService projects;
    private final AssignmentRepository assignments;
    private final AccountRepository accounts;
    private final SettingsRepository settings;

    AssignmentService(ProjectService projects, AssignmentRepository assignments, AccountRepository accounts,
            SettingsRepository settings) {
        this.projects = projects;
        this.assignments = assignments;
        this.accounts = accounts;
        this.settings = settings;
    }

    Assignments get(long projectId) {
        projects.get(projectId);
        return new Assignments(assignments.members(projectId, "VENDOR"), assignments.members(projectId, "ENGINEER"));
    }

    Team team(long projectId) {
        projects.get(projectId);
        return new Team(assignments.engineers(projectId),
                assignments.vendors(projectId, IndiaTime.today(), settings.get().delayAfterDays()));
    }

    /** Sets the vendors and engineers on the project in one call: anyone not listed is unassigned. */
    @Transactional
    Assignments set(long projectId, AssignRequest request) {
        projects.get(projectId);
        List<Long> vendors = distinct(request.vendorIds());
        List<Long> engineers = distinct(request.engineerIds());
        requireRole("vendorIds", vendors, "VENDOR");
        requireRole("engineerIds", engineers, "ENGINEER");
        List<Long> team = Stream.concat(vendors.stream(), engineers.stream()).toList();
        assignments.removeFieldUsersExcept(projectId, team);
        for (long user : team) {
            assignments.assign(user, projectId);
        }
        return get(projectId);
    }

    private void requireRole(String field, List<Long> ids, String role) {
        if (!ids.isEmpty() && accounts.countWithRole(ids, role) != ids.size()) {
            throw ApiException.badRequest(field + " must all be existing " + role.toLowerCase() + " accounts");
        }
    }

    private static List<Long> distinct(List<Long> ids) {
        return ids == null ? List.of() : ids.stream().distinct().toList();
    }
}
