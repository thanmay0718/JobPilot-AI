package com.placementpilot.backend.job.collection.normalization;

import com.placementpilot.backend.job.entity.SkillRequirementType;
import com.placementpilot.backend.skill.entity.SkillCategory;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic, regex-based technical skill extractor for real ATS job descriptions.
 * Uses strict token boundaries and disambiguation guards so unrelated terms
 * (e.g. Java vs JavaScript, React vs React Native, SQL vs PostgreSQL, Spring vs Spring Boot,
 * Go vs English verb "go") are never conflated.
 */
@Service
public class JobSkillExtractorService {

    public record ExtractedSkill(
            String displayName,
            String normalizedName,
            SkillCategory category,
            SkillRequirementType requirementType
    ) {
    }

    private record SkillRule(
            String displayName,
            String normalizedName,
            SkillCategory category,
            Pattern pattern
    ) {
    }

    private static final Pattern HTML_TAG = Pattern.compile("<[^>]+>");
    private static final Pattern PREFERRED_HEADER = Pattern.compile(
            "(?i)(?:^|\\n|\\.)\\s*(?:nice[- ]to[- ]have|preferred(?:\\s+qualifications?|\\s+skills?)?|bonus(?:\\s+points?|\\s+skills?)?|good\\s+to\\s+have|plus(?:\\s+points?)?|additional(?:\\s+preferred)?\\s+qualifications?)\\s*:?"
    );

    private static final List<SkillRule> RULES = List.of(
            // Languages — ordered with longer/more specific tokens checked via negative lookahead/lookbehind
            new SkillRule("JavaScript", "javascript", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])javascript(?![A-Za-z0-9])")),
            new SkillRule("TypeScript", "typescript", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])typescript(?![A-Za-z0-9])")),
            new SkillRule("Java", "java", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])java(?!script|\\s*script)(?![A-Za-z0-9])")),
            new SkillRule("Python", "python", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])python3?(?![A-Za-z0-9])")),
            new SkillRule("Go", "go", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])golang(?![A-Za-z0-9])|(?<=\\b(?:in|with|using|and|or|,|/)\\s)Go(?=\\s*(?:,|/|\\band\\b|\\bor\\b|\\(|\\)|\\.|$))")),
            new SkillRule("C++", "c++", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])(?:c\\+\\+|cpp)(?![A-Za-z0-9])")),
            new SkillRule("C#", "c#", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])(?:c#|csharp)(?![A-Za-z0-9])")),
            new SkillRule("Kotlin", "kotlin", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])kotlin(?![A-Za-z0-9])")),
            new SkillRule("Scala", "scala", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])scala(?![A-Za-z0-9])")),
            new SkillRule("Rust", "rust", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])rust(?![A-Za-z0-9])")),
            new SkillRule("Ruby", "ruby", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])ruby(?![A-Za-z0-9])")),
            new SkillRule("Swift", "swift", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])swift(?![A-Za-z0-9])")),
            new SkillRule("PHP", "php", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])php(?![A-Za-z0-9])")),
            new SkillRule("HTML", "html", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])html5?(?![A-Za-z0-9])")),
            new SkillRule("CSS", "css", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])css3?(?![A-Za-z0-9])")),

            // Frameworks & runtimes
            new SkillRule("Spring Boot", "spring boot", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])spring[\\s-]+boot(?![A-Za-z0-9])")),
            new SkillRule("Spring", "spring", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])spring(?!\\s+boot|-boot)(?:\\s+framework)?(?![A-Za-z0-9])\\b")),
            new SkillRule("React Native", "react native", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])react[\\s-]+native(?![A-Za-z0-9])")),
            new SkillRule("React", "react", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])react(?:\\.js|js)?(?!\\s+native|-native)(?![A-Za-z0-9])")),
            new SkillRule("Angular", "angular", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])angular(?:js)?(?![A-Za-z0-9])")),
            new SkillRule("Vue.js", "vue.js", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])vue(?:\\.js|js)?(?![A-Za-z0-9])")),
            new SkillRule("Next.js", "next.js", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])next(?:\\.js|js)(?![A-Za-z0-9])")),
            new SkillRule("Node.js", "node.js", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])node(?:\\.js|js|\\s+js)(?![A-Za-z0-9])")),
            new SkillRule("Express.js", "express.js", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])express(?:\\.js|js)(?![A-Za-z0-9])")),
            new SkillRule("Django", "django", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])django(?![A-Za-z0-9])")),
            new SkillRule("Flask", "flask", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])flask(?![A-Za-z0-9])")),
            new SkillRule("FastAPI", "fastapi", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])fastapi(?![A-Za-z0-9])")),
            new SkillRule("Hibernate", "hibernate", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])hibernate(?![A-Za-z0-9])")),
            new SkillRule("GraphQL", "graphql", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])graphql(?![A-Za-z0-9])")),
            new SkillRule("REST APIs", "rest", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])(?:rest(?:ful)?\\s+apis?|restful)(?![A-Za-z0-9])")),
            new SkillRule("Microservices", "microservices", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])micro[- ]?services?(?![A-Za-z0-9])")),
            new SkillRule("Kafka", "kafka", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])kafka(?![A-Za-z0-9])")),
            new SkillRule("Spark", "spark", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])apache\\s+spark(?![A-Za-z0-9])")),
            new SkillRule("PyTorch", "pytorch", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])pytorch(?![A-Za-z0-9])")),
            new SkillRule("TensorFlow", "tensorflow", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])tensorflow(?![A-Za-z0-9])")),
            new SkillRule("Tailwind CSS", "tailwind css", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])tailwind(?:\\s*css)?(?![A-Za-z0-9])")),

            // Databases
            new SkillRule("PostgreSQL", "postgresql", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])(?:postgresql|postgres|psql)(?![A-Za-z0-9])")),
            new SkillRule("MySQL", "mysql", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])mysql(?![A-Za-z0-9])")),
            new SkillRule("MongoDB", "mongodb", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])(?:mongodb|mongo)(?![A-Za-z0-9])")),
            new SkillRule("Redis", "redis", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])redis(?![A-Za-z0-9])")),
            new SkillRule("Elasticsearch", "elasticsearch", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])elastic\\s*search(?![A-Za-z0-9])")),
            new SkillRule("Cassandra", "cassandra", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])cassandra(?![A-Za-z0-9])")),
            new SkillRule("DynamoDB", "dynamodb", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])dynamodb(?![A-Za-z0-9])")),
            new SkillRule("Snowflake", "snowflake", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])snowflake(?![A-Za-z0-9])")),
            new SkillRule("SQL", "sql", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])sql(?![A-Za-z0-9])")),
            new SkillRule("NoSQL", "nosql", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])nosql(?![A-Za-z0-9])")),

            // Cloud & DevOps
            new SkillRule("AWS", "aws", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])(?:aws|amazon\\s+web\\s+services)(?![A-Za-z0-9])")),
            new SkillRule("GCP", "gcp", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])(?:gcp|google\\s+cloud)(?![A-Za-z0-9])")),
            new SkillRule("Azure", "azure", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])azure(?![A-Za-z0-9])")),
            new SkillRule("Docker", "docker", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])docker(?![A-Za-z0-9])")),
            new SkillRule("Kubernetes", "kubernetes", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])(?:kubernetes|k8s)(?![A-Za-z0-9])")),
            new SkillRule("Terraform", "terraform", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])terraform(?![A-Za-z0-9])")),
            new SkillRule("CI/CD", "ci/cd", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])(?:ci/cd|ci-cd|cicd)(?![A-Za-z0-9])")),
            new SkillRule("Linux", "linux", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])linux(?![A-Za-z0-9])")),
            new SkillRule("Git", "git", SkillCategory.TOOL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])git(?!hub|lab)(?![A-Za-z0-9])")),

            // Core CS
            new SkillRule("DSA", "dsa", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])(?:dsa|data\\s+structures\\s+(?:and|&)\\s+algorithms)(?![A-Za-z0-9])")),
            new SkillRule("System Design", "system design", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])(?:system\\s+design|distributed\\s+systems?)(?![A-Za-z0-9])")),
            new SkillRule("Operating Systems", "operating systems", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])operating\\s+systems?(?![A-Za-z0-9])")),
            new SkillRule("DBMS", "dbms", SkillCategory.TECHNICAL,
                    Pattern.compile("(?i)(?<![A-Za-z0-9])(?:dbms|database\\s+management\\s+systems?)(?![A-Za-z0-9])"))
    );

    public List<ExtractedSkill> extract(String rawDescription) {
        if (rawDescription == null || rawDescription.isBlank()) {
            return List.of();
        }
        String text = cleanText(rawDescription);
        if (text.isBlank()) {
            return List.of();
        }

        String requiredSection = text;
        String preferredSection = "";
        Matcher headerMatcher = PREFERRED_HEADER.matcher(text);
        if (headerMatcher.find()) {
            requiredSection = text.substring(0, headerMatcher.start());
            preferredSection = text.substring(headerMatcher.start());
        }

        Map<String, ExtractedSkill> found = new LinkedHashMap<>();
        for (SkillRule rule : RULES) {
            if (isTechWordMatch(rule, requiredSection)) {
                found.put(rule.normalizedName(), new ExtractedSkill(
                        rule.displayName(),
                        rule.normalizedName(),
                        rule.category(),
                        SkillRequirementType.REQUIRED
                ));
            } else if (!preferredSection.isEmpty() && isTechWordMatch(rule, preferredSection)) {
                found.put(rule.normalizedName(), new ExtractedSkill(
                        rule.displayName(),
                        rule.normalizedName(),
                        rule.category(),
                        SkillRequirementType.PREFERRED
                ));
            }
        }
        return List.copyOf(found.values());
    }

    private static boolean isTechWordMatch(SkillRule rule, String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        Matcher m = rule.pattern().matcher(text);
        while (m.find()) {
            // Disambiguate bare "spring" in prose like "spring 2026" or "spring internship"
            if ("spring".equals(rule.normalizedName())) {
                String tail = text.substring(m.end()).toLowerCase(Locale.ROOT);
                if (tail.matches("^\\s*(?:20\\d{2}|intern|internship|semester|term|cohort|cycle|season).*")) {
                    continue;
                }
            }
            return true;
        }
        return false;
    }

    private static String cleanText(String raw) {
        String s = raw
                .replaceAll("(?i)<br\\s*/?>", "\n")
                .replaceAll("(?i)</(p|li|div|h[1-6]|tr)>", "\n")
                .replaceAll(HTML_TAG.pattern(), " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&ndash;", "-")
                .replace("&mdash;", "—")
                .replace("&#39;", "'")
                .replace("&quot;", "\"")
                .replace('\u00a0', ' ');
        return s.replaceAll("[ \\t\\r]+", " ").replaceAll("\\n{2,}", "\n").trim();
    }
}
