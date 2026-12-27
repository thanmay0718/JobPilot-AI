package com.placementpilot.backend.matching;

import com.placementpilot.backend.matching.dto.MatchDtos.AiMatchCandidateInput;
import com.placementpilot.backend.matching.dto.MatchDtos.AiMatchJobInput;
import com.placementpilot.backend.matching.dto.MatchDtos.AiMatchLocationInput;
import com.placementpilot.backend.matching.dto.MatchDtos.AiMatchScoreRequest;
import com.placementpilot.backend.matching.service.MatchInputFingerprintService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class MatchInputFingerprintServiceTest {

    private final MatchInputFingerprintService service = new MatchInputFingerprintService();

    private AiMatchScoreRequest request(List<String> candSkills, List<String> reqSkills, String wm) {
        return new AiMatchScoreRequest(
                new AiMatchCandidateInput(candSkills, 0, "ESTIMATED", "HIGH", 2025,
                        List.of("JAVA_BACKEND_DEVELOPER"), List.of("Hyderabad", "Bengaluru"), "ANY", true),
                new AiMatchJobInput("Java Backend Developer", "JAVA_BACKEND_DEVELOPER",
                        reqSkills, List.of("Git"), 0.0, 2.0, 2024, 2026, wm,
                        List.of(new AiMatchLocationInput("Hyderabad", "Telangana", "IN", false)))
        );
    }

    @Test
    void fingerprintIsDeterministicAndOrderIndependent() {
        UUID u = UUID.randomUUID();
        UUID j = UUID.randomUUID();
        UUID r = UUID.randomUUID();
        UUID p = UUID.randomUUID();

        String fp1 = service.computeFingerprint(u, j, r, p, "1.0@t1", "v1.0.0-deterministic",
                request(List.of("Java", "Spring Boot", "PostgreSQL"), List.of("Java", "Spring Boot"), "HYBRID"));
        String fp2 = service.computeFingerprint(u, j, r, p, "1.0@t1", "v1.0.0-deterministic",
                request(List.of("postgresql", "JAVA", "spring boot"), List.of("Spring Boot", "java"), "hybrid"));

        assertThat(fp1).hasSize(64).isEqualTo(fp2);
    }

    @Test
    void fingerprintChangesWhenResumeJobOrAlgorithmChanges() {
        UUID u = UUID.randomUUID();
        UUID j = UUID.randomUUID();
        UUID r = UUID.randomUUID();
        UUID p = UUID.randomUUID();

        String base = service.computeFingerprint(u, j, r, p, "1.0@t1", "v1.0.0-deterministic",
                request(List.of("Java"), List.of("Java"), "HYBRID"));
        String newResumeRev = service.computeFingerprint(u, j, r, p, "1.0@t2", "v1.0.0-deterministic",
                request(List.of("Java"), List.of("Java"), "HYBRID"));
        String newJobSkill = service.computeFingerprint(u, j, r, p, "1.0@t1", "v1.0.0-deterministic",
                request(List.of("Java"), List.of("Java", "Docker"), "HYBRID"));
        String newAlgo = service.computeFingerprint(u, j, r, p, "1.0@t1", "v1.1.0-deterministic",
                request(List.of("Java"), List.of("Java"), "HYBRID"));
        String newWorkMode = service.computeFingerprint(u, j, r, p, "1.0@t1", "v1.0.0-deterministic",
                request(List.of("Java"), List.of("Java"), "ONSITE"));

        assertThat(base).isNotEqualTo(newResumeRev);
        assertThat(base).isNotEqualTo(newJobSkill);
        assertThat(base).isNotEqualTo(newAlgo);
        assertThat(base).isNotEqualTo(newWorkMode);
    }
}
