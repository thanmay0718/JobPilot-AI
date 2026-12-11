package com.placementpilot.backend.job.collection.normalization;

import com.placementpilot.backend.common.model.RoleCategory;

/**
 * Deterministic title-based classifier mapping provider job titles onto the five
 * canonical PlacementPilot role categories. Order of rules matters; the first match wins.
 */
public final class RoleCategoryClassifier {

    private RoleCategoryClassifier() {
    }

    public static RoleCategory classify(String title) {
        if (title == null || title.isBlank()) {
            return RoleCategory.SDE_SOFTWARE_ENGINEER;
        }
        String lower = title.toLowerCase();

        if (lower.contains("intern")) {
            return RoleCategory.SOFTWARE_ENGINEERING_INTERN;
        }
        if (lower.contains("graduate engineer trainee") || lower.contains("graduate trainee")) {
            return RoleCategory.GRADUATE_ENGINEER_TRAINEE;
        }
        if (lower.contains("full stack") || lower.contains("fullstack") || lower.contains("full-stack")) {
            return RoleCategory.FULL_STACK_DEVELOPER;
        }
        boolean mentionsJava = lower.contains("java") || lower.contains("j2ee");
        boolean mentionsBackend = lower.contains("backend") || lower.contains("back-end") || lower.contains("back end");
        if (mentionsJava && mentionsBackend) {
            return RoleCategory.JAVA_BACKEND_DEVELOPER;
        }
        return RoleCategory.SDE_SOFTWARE_ENGINEER;
    }
}
