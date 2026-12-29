package com.placementpilot.backend.job.collection.normalization;

import com.placementpilot.backend.job.entity.SkillRequirementType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class JobSkillExtractorServiceTest {

    private final JobSkillExtractorService extractor = new JobSkillExtractorService();

    @Test
    void disambiguatesJavaVsJavaScriptReactVsReactNativeSpringVsSpringBootAndSqlVsPostgres() {
        String html = """
                <p>Requirements:</p>
                <ul>
                  <li>Strong experience in JavaScript and TypeScript</li>
                  <li>Experience with React Native for mobile apps</li>
                  <li>Hands-on with PostgreSQL and Spring Boot microservices</li>
                  <li>Familiarity with NodeJS and REST APIs</li>
                </ul>
                <p>Nice to have:</p>
                <ul>
                  <li>Docker and Kubernetes</li>
                </ul>
                <p>We will go over system design in the final interview.</p>
                """;

        List<JobSkillExtractorService.ExtractedSkill> extracted = extractor.extract(html);
        Map<String, SkillRequirementType> byName = extracted.stream()
                .collect(Collectors.toMap(
                        JobSkillExtractorService.ExtractedSkill::normalizedName,
                        JobSkillExtractorService.ExtractedSkill::requirementType
                ));

        assertThat(byName).containsEntry("javascript", SkillRequirementType.REQUIRED);
        assertThat(byName).containsEntry("typescript", SkillRequirementType.REQUIRED);
        assertThat(byName).doesNotContainKey("java");

        assertThat(byName).containsEntry("react native", SkillRequirementType.REQUIRED);
        assertThat(byName).doesNotContainKey("react");

        assertThat(byName).containsEntry("spring boot", SkillRequirementType.REQUIRED);
        assertThat(byName).doesNotContainKey("spring");

        assertThat(byName).containsEntry("postgresql", SkillRequirementType.REQUIRED);
        assertThat(byName).doesNotContainKey("sql");

        assertThat(byName).containsEntry("node.js", SkillRequirementType.REQUIRED);
        assertThat(byName).containsEntry("rest", SkillRequirementType.REQUIRED);
        assertThat(byName).containsEntry("microservices", SkillRequirementType.REQUIRED);
        assertThat(byName).containsEntry("docker", SkillRequirementType.PREFERRED);
        assertThat(byName).containsEntry("kubernetes", SkillRequirementType.PREFERRED);
        assertThat(byName).doesNotContainKey("go");
    }

    @Test
    void ignoresSpringSeasonWordsAndDetectsStandaloneJavaAndSql() {
        String desc = "Join our Spring 2027 internship cohort! Required: Core Java, SQL, and Spring Framework.";
        List<String> names = extractor.extract(desc).stream()
                .map(JobSkillExtractorService.ExtractedSkill::normalizedName)
                .toList();

        assertThat(names).contains("java", "sql", "spring");
        assertThat(names).doesNotContain("javascript", "spring boot", "postgresql");
    }

    @Test
    void returnsEmptyForNullOrBlankDescription() {
        assertThat(extractor.extract(null)).isEmpty();
        assertThat(extractor.extract("   ")).isEmpty();
    }
}
