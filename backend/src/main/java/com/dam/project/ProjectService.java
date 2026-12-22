package com.dam.project;

import com.dam.common.ApiException;
import com.dam.common.IndiaTime;
import com.dam.settings.SettingsRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Creating, reading, renaming and deleting projects. Tasks are handled in the task package. */
@Service
public class ProjectService {

    private final ProjectRepository projects;
    private final SettingsRepository settings;

    ProjectService(ProjectRepository projects, SettingsRepository settings) {
        this.projects = projects;
        this.settings = settings;
    }

    ProjectSummary create(ProjectRequest request) {
        return get(projects.insert(request));
    }

    public List<ProjectSummary> list() {
        return projects.list(IndiaTime.today(), settings.get().delayAfterDays());
    }

    /** 404 when the project does not exist. */
    public ProjectSummary get(long id) {
        return projects.find(id, IndiaTime.today(), settings.get().delayAfterDays())
                .orElseThrow(ProjectService::notFound);
    }

    /** Replaces title and start date (null clears it); a null status keeps the current one. Tasks are not touched. */
    ProjectSummary update(long id, ProjectRequest request) {
        if (!projects.update(id, request)) {
            throw notFound();
        }
        return get(id);
    }

    /**
     * Permanently deletes the project with its tasks and assignments. If vendors already reported progress,
     * this is a 409 unless force is true, which also deletes that history and its attachments.
     */
    @Transactional
    void delete(long id, boolean force) {
        get(id);
        long reports = projects.countProgressUpdates(id);
        if (reports > 0 && !force) {
            throw ApiException.conflict("Project has " + reports + " progress updates; use force=true to delete them too");
        }
        projects.deleteWithEverything(id);
    }

    static ApiException notFound() {
        return ApiException.notFound("Project not found");
    }
}
