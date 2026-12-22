package com.dam.progress;

import com.dam.common.ApiException;
import java.util.List;
import org.springframework.web.multipart.MultipartFile;

/** What a progress report may attach. */
final class AttachmentRules {

    static final int MAX_FILES = 5;
    static final long MAX_FILE_BYTES = 10L * 1024 * 1024;

    private AttachmentRules() {}

    /** Rejects empty, too many or oversized files. At least one attachment is required. */
    static List<MultipartFile> check(List<MultipartFile> files) {
        List<MultipartFile> given = files == null ? List.of() : files.stream().filter(f -> !f.isEmpty()).toList();
        if (given.isEmpty() || given.size() > MAX_FILES) {
            throw ApiException.badRequest("Attach between 1 and " + MAX_FILES + " files in the 'files' field");
        }
        if (given.stream().anyMatch(f -> f.getSize() > MAX_FILE_BYTES)) {
            throw ApiException.badRequest("Each file must be at most 10 MB");
        }
        return given;
    }
}
