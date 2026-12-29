package com.placementpilot.backend.job.collection.normalization;

import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Deterministic, zero-migration role classifier that accurately distinguishes
 * software engineering roles, technical customer-facing roles, engineering
 * leadership/management, and non-engineering roles without defaulting unknown
 * titles to Software Engineer.
 */
@Service
public class RoleClassificationService {

    public enum RoleFamily {
        ENGINEERING,
        TECHNICAL_CUSTOMER_FACING,
        ENGINEERING_MANAGEMENT,
        NON_ENGINEERING,
        UNKNOWN
    }

    public enum DetailedRoleType {
        // Engineering
        SOFTWARE_ENGINEERING_INTERN(RoleFamily.ENGINEERING),
        GRADUATE_ENGINEER_TRAINEE(RoleFamily.ENGINEERING),
        JAVA_DEVELOPER(RoleFamily.ENGINEERING),
        BACKEND_DEVELOPER(RoleFamily.ENGINEERING),
        FULL_STACK_DEVELOPER(RoleFamily.ENGINEERING),
        FRONTEND_DEVELOPER(RoleFamily.ENGINEERING),
        MOBILE_DEVELOPER(RoleFamily.ENGINEERING),
        DATA_ENGINEER(RoleFamily.ENGINEERING),
        MACHINE_LEARNING_ENGINEER(RoleFamily.ENGINEERING),
        AI_ENGINEER(RoleFamily.ENGINEERING),
        DEVOPS_ENGINEER(RoleFamily.ENGINEERING),
        CLOUD_ENGINEER(RoleFamily.ENGINEERING),
        SECURITY_ENGINEER(RoleFamily.ENGINEERING),
        QA_AUTOMATION_ENGINEER(RoleFamily.ENGINEERING),
        PLATFORM_ENGINEER(RoleFamily.ENGINEERING),
        SOFTWARE_ENGINEER(RoleFamily.ENGINEERING),

        // Technical customer-facing
        SOLUTIONS_ENGINEER(RoleFamily.TECHNICAL_CUSTOMER_FACING),
        SALES_ENGINEER(RoleFamily.TECHNICAL_CUSTOMER_FACING),
        FORWARD_DEPLOYED_ENGINEER(RoleFamily.TECHNICAL_CUSTOMER_FACING),
        TECHNICAL_CONSULTANT(RoleFamily.TECHNICAL_CUSTOMER_FACING),
        TECHNICAL_SUPPORT_ENGINEER(RoleFamily.TECHNICAL_CUSTOMER_FACING),

        // Engineering leadership / management
        ENGINEERING_MANAGER(RoleFamily.ENGINEERING_MANAGEMENT),

        // Non-engineering
        EXECUTIVE_LEADERSHIP(RoleFamily.NON_ENGINEERING),
        SALES(RoleFamily.NON_ENGINEERING),
        BUSINESS_DEVELOPMENT(RoleFamily.NON_ENGINEERING),
        ACCOUNT_MANAGEMENT(RoleFamily.NON_ENGINEERING),
        MARKETING(RoleFamily.NON_ENGINEERING),
        RECRUITMENT(RoleFamily.NON_ENGINEERING),
        HUMAN_RESOURCES(RoleFamily.NON_ENGINEERING),
        FINANCE(RoleFamily.NON_ENGINEERING),
        LEGAL(RoleFamily.NON_ENGINEERING),
        OPERATIONS(RoleFamily.NON_ENGINEERING),
        CUSTOMER_SUPPORT(RoleFamily.NON_ENGINEERING),
        PRODUCT_MANAGEMENT(RoleFamily.NON_ENGINEERING),
        DESIGN(RoleFamily.NON_ENGINEERING),
        OTHER(RoleFamily.NON_ENGINEERING),

        UNKNOWN(RoleFamily.UNKNOWN);

        private final RoleFamily family;

        DetailedRoleType(RoleFamily family) {
            this.family = family;
        }

        public RoleFamily family() {
            return family;
        }
    }

    public record RoleClassification(
            DetailedRoleType roleType,
            RoleFamily family,
            boolean seniorOrLeadership,
            boolean internshipOrEntryHint,
            String reason
    ) {
    }

    private static final Pattern SENIORITY_PATTERN = Pattern.compile(
            "(?i)\\b(?:senior|sr\\.?|staff|principal|distinguished|architect|head\\s+of|vp|vice\\s+president|director|chief|cxo|founding|lead\\s+engineer|engineering\\s+manager|manager|sde[- ]?[3-9]|sde[- ]?(?:iii|iv)|l[5-9]|e[5-9])\\b"
    );
    private static final Pattern INTERN_PATTERN = Pattern.compile("(?i)\\bintern(?:ship|s)?\\b");
    private static final Pattern ENTRY_HINT_PATTERN = Pattern.compile(
            "(?i)\\b(?:fresher|fresh\\s+graduate|new\\s+grad(?:uate)?|graduate\\s+engineer\\s+trainee|graduate\\s+trainee|entry[- ]level|junior|jr\\.?|associate\\s+software|sde[- ]?1|sde[- ]?i)\\b"
    );

    // Non-engineering & executive patterns (checked before generic engineering words)
    private static final Pattern EXEC_PATTERN = Pattern.compile(
            "(?i)\\b(?:vice\\s+president|vp\\b|svp\\b|evp\\b|chief\\s+\\w+\\s+officer|ceo|cto|cfo|coo|cro|cmo|general\\s+counsel|head\\s+of\\s+(?:sales|revenue|marketing|growth|partnerships|accounts|people|hr|finance|legal|operations|customer))\\b"
    );
    private static final Pattern RECRUIT_PATTERN = Pattern.compile(
            "(?i)\\b(?:recruiter|recruiting|talent\\s+acquisition|sourcer|staffing)\\b"
    );
    private static final Pattern HR_PATTERN = Pattern.compile(
            "(?i)\\b(?:human\\s+resources|\\bhr\\b|people\\s+ops|people\\s+operations|people\\s+partner|payroll|compensation\\s+and\\s+benefits)\\b"
    );
    private static final Pattern FINANCE_PATTERN = Pattern.compile(
            "(?i)\\b(?:accountant|accounting|accounts\\s+(?:receivable|payable)|finance|financial|treasury|underwriter|audit(?:or)?|tax\\b|fp&a|billing|wealth|portfolio\\s+specialist)\\b"
    );
    private static final Pattern LEGAL_PATTERN = Pattern.compile(
            "(?i)\\b(?:legal|counsel|attorney|compliance|paralegal|regulatory|privacy\\s+counsel)\\b"
    );
    private static final Pattern SALES_AE_PATTERN = Pattern.compile(
            "(?i)\\b(?:account\\s+executive|\\bsdr\\b|\\bbdr\\b|sales\\s+(?:development|manager|specialist|lead|director|rep|representative|enablement|operations)|enterprise\\s+sales|regional\\s+sales|revenue\\s+partnerships|field\\s+sdr|go-to-market)\\b"
    );
    private static final Pattern BIZDEV_PATTERN = Pattern.compile(
            "(?i)\\b(?:business\\s+development|partnerships?\\s+manager|strategic\\s+partnerships|channel\\s+manager|alliance|partner\\s+enablement)\\b"
    );
    private static final Pattern ACCOUNT_MGMT_PATTERN = Pattern.compile(
            "(?i)\\b(?:account\\s+manager|key\\s+account|customer\\s+success|client\\s+partner|engagement\\s+(?:manager|principal)|deployment\\s+strategist)\\b"
    );
    private static final Pattern MARKETING_PATTERN = Pattern.compile(
            "(?i)\\b(?:marketing|content\\s+(?:lead|creator|writer|strategist)|social\\s+media|brand\\s+manager|events?\\s+(?:&|and)?\\s*community|communications?|copywriter|public\\s+relations|seo\\b|growth\\s+marketing|product\\s+marketing)\\b"
    );
    private static final Pattern DESIGN_PATTERN = Pattern.compile(
            "(?i)\\b(?:product\\s+designer|ui/ux|ux\\s+designer|ui\\s+designer|visual\\s+designer|graphic\\s+designer|motion\\s+designer|video\\s+editor|creative\\s+director|illustrator)\\b"
    );
    private static final Pattern PRODUCT_MGMT_PATTERN = Pattern.compile(
            "(?i)\\b(?:product\\s+manager|product\\s+owner|program\\s+manager|project\\s+manager|product\\s+research|outcomes?\\s+lead)\\b"
    );
    private static final Pattern SUPPORT_PATTERN = Pattern.compile(
            "(?i)\\b(?:customer\\s+support|customer\\s+care|help\\s+desk|service\\s+desk|data\\s+annotator|technical\\s+writer|operations\\s+associate|executive\\s+assistant|office\\s+manager|coordinator)\\b"
    );

    // Technical customer-facing roles (distinguished from core SWE)
    private static final Pattern SOLUTIONS_ENG_PATTERN = Pattern.compile(
            "(?i)\\b(?:solutions?\\s+engineer(?:ing)?|solution\\s+architect|solutions?\\s+lead|partner\\s+solutions)\\b"
    );
    private static final Pattern SALES_ENG_PATTERN = Pattern.compile(
            "(?i)\\b(?:sales\\s+engineer(?:ing)?|pre-?sales\\s+engineer)\\b"
    );
    private static final Pattern FDE_PATTERN = Pattern.compile(
            "(?i)\\b(?:forward\\s+deployed\\s+(?:software\\s+)?engineer|field\\s+engineer)\\b"
    );
    private static final Pattern TECH_CONSULTANT_PATTERN = Pattern.compile(
            "(?i)\\b(?:technical\\s+consultant|implementation\\s+engineer|customer\\s+engineer)\\b"
    );
    private static final Pattern TECH_SUPPORT_ENG_PATTERN = Pattern.compile(
            "(?i)\\b(?:technical\\s+support\\s+engineer|support\\s+engineer|application\\s+support\\s+engineer)\\b"
    );

    // Engineering management
    private static final Pattern ENG_MGR_PATTERN = Pattern.compile(
            "(?i)\\b(?:engineering\\s+manager|manager,?\\s+software\\s+engineering|director\\s+of\\s+engineering|vp\\s+of\\s+engineering|software\\s+development\\s+manager|tech\\s+lead\\s+manager)\\b"
    );

    // Engineering core
    private static final Pattern ENG_INTERN_CUE = Pattern.compile(
            "(?i)\\b(?:software|sde|swe|backend|back-end|frontend|front-end|full[- ]?stack|java|python|web|mobile|data|ml|machine\\s+learning|ai|devops|cloud|qa|test|engineering|developer|programmer)\\b"
    );
    private static final Pattern GET_PATTERN = Pattern.compile("(?i)\\b(?:graduate\\s+engineer\\s+trainee|graduate\\s+trainee)\\b");
    private static final Pattern FULL_STACK_PATTERN = Pattern.compile("(?i)\\bfull[- ]?stack\\b");
    private static final Pattern JAVA_PATTERN = Pattern.compile("(?i)\\b(?:java|j2ee|spring\\s*boot)\\b");
    private static final Pattern BACKEND_PATTERN = Pattern.compile("(?i)\\b(?:back[- ]?end|server[- ]?side|api\\s+engineer)\\b");
    private static final Pattern FRONTEND_PATTERN = Pattern.compile("(?i)\\b(?:front[- ]?end|ui\\s+engineer|web\\s+developer|react\\s+developer)\\b");
    private static final Pattern MOBILE_PATTERN = Pattern.compile("(?i)\\b(?:mobile|android|ios|react\\s+native|flutter|kotlin\\s+developer|swift\\s+developer)\\b");
    private static final Pattern DATA_ENG_PATTERN = Pattern.compile("(?i)\\b(?:data\\s+engineer|analytics\\s+engineer|etl\\s+developer|big\\s+data\\s+engineer)\\b");
    private static final Pattern ML_ENG_PATTERN = Pattern.compile("(?i)\\b(?:machine\\s+learning\\s+engineer|ml\\s+engineer|applied\\s+scientist|research\\s+engineer)\\b");
    private static final Pattern AI_ENG_PATTERN = Pattern.compile("(?i)\\b(?:ai\\s+engineer|llm\\s+engineer|genai\\s+engineer|nlp\\s+engineer)\\b");
    private static final Pattern DEVOPS_PATTERN = Pattern.compile("(?i)\\b(?:devops|sre|site\\s+reliability|release\\s+engineer|build\\s+engineer)\\b");
    private static final Pattern CLOUD_PATTERN = Pattern.compile("(?i)\\b(?:cloud\\s+engineer|cloud\\s+infrastructure)\\b");
    private static final Pattern SECURITY_PATTERN = Pattern.compile("(?i)\\b(?:security\\s+engineer|appsec|infosec\\s+engineer|cyber\\s*security\\s+engineer)\\b");
    private static final Pattern QA_PATTERN = Pattern.compile("(?i)\\b(?:qa\\s+engineer|sdet|quality\\s+assurance\\s+engineer|test\\s+automation|automation\\s+engineer|performance\\s+engineer)\\b");
    private static final Pattern PLATFORM_PATTERN = Pattern.compile("(?i)\\b(?:platform\\s+engineer|infrastructure\\s+engineer|systems\\s+engineer|distributed\\s+systems\\s+engineer)\\b");
    private static final Pattern CORE_SWE_PATTERN = Pattern.compile(
            "(?i)\\b(?:software\\s+development\\s+engineer|software\\s+engineer|software\\s+developer|\\bsde\\b|\\bswe\\b|application\\s+developer|web\\s+engineer|member\\s+of\\s+technical\\s+staff)\\b"
    );

    public RoleClassification classify(String rawTitle) {
        if (rawTitle == null || rawTitle.isBlank()) {
            return new RoleClassification(DetailedRoleType.UNKNOWN, RoleFamily.UNKNOWN, false, false,
                    "Job title is missing.");
        }
        String title = rawTitle.trim();
        String lower = title.toLowerCase(Locale.ROOT);
        boolean senior = SENIORITY_PATTERN.matcher(title).find();
        boolean isIntern = INTERN_PATTERN.matcher(title).find();
        boolean entryHint = isIntern || ENTRY_HINT_PATTERN.matcher(title).find();

        // 1. Engineering leadership/management must never be treated as entry-level SWE.
        if (ENG_MGR_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.ENGINEERING_MANAGER, true, false,
                    "Engineering management/leadership role.");
        }

        // 2. Technical customer-facing roles (distinguished from core SWE).
        if (SALES_ENG_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.SALES_ENGINEER, senior, entryHint,
                    "Technical customer-facing Sales Engineer role.");
        }
        if (SOLUTIONS_ENG_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.SOLUTIONS_ENGINEER, senior, entryHint,
                    "Technical customer-facing Solutions Engineer/Architect role.");
        }
        if (FDE_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.FORWARD_DEPLOYED_ENGINEER, senior, entryHint,
                    "Customer-facing Forward Deployed Engineer role.");
        }
        if (TECH_SUPPORT_ENG_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.TECHNICAL_SUPPORT_ENGINEER, senior, entryHint,
                    "Technical Support Engineer role.");
        }
        if (TECH_CONSULTANT_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.TECHNICAL_CONSULTANT, senior, entryHint,
                    "Technical Consultant / Implementation Engineer role.");
        }

        // 3. Executive leadership and non-engineering functions.
        if (EXEC_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.EXECUTIVE_LEADERSHIP, true, false,
                    "Executive leadership role.");
        }
        if (RECRUIT_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.RECRUITMENT, senior, false, "Recruitment / talent role.");
        }
        if (HR_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.HUMAN_RESOURCES, senior, false, "Human Resources role.");
        }
        if (FINANCE_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.FINANCE, senior, false, "Finance / audit / risk role.");
        }
        if (LEGAL_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.LEGAL, senior, false, "Legal / compliance role.");
        }
        if (SALES_AE_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.SALES, senior, false, "Sales / revenue role.");
        }
        if (BIZDEV_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.BUSINESS_DEVELOPMENT, senior, false, "Business development / partnerships role.");
        }
        if (ACCOUNT_MGMT_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.ACCOUNT_MANAGEMENT, senior, false, "Account management / customer success role.");
        }
        if (MARKETING_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.MARKETING, senior, false, "Marketing / content / events role.");
        }
        if (DESIGN_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.DESIGN, senior, false, "Design / creative / media role.");
        }
        if (PRODUCT_MGMT_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.PRODUCT_MANAGEMENT, senior, false, "Product / program management role.");
        }

        // 4. Internships — distinguish engineering vs non-engineering internships.
        if (isIntern) {
            if (ENG_INTERN_CUE.matcher(lower).find()) {
                return result(DetailedRoleType.SOFTWARE_ENGINEERING_INTERN, false, true,
                        "Software / engineering internship.");
            }
            return result(DetailedRoleType.OTHER, false, true,
                    "Non-engineering internship.");
        }

        // 5. Core engineering roles.
        if (GET_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.GRADUATE_ENGINEER_TRAINEE, false, true, "Graduate Engineer Trainee role.");
        }
        if (FULL_STACK_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.FULL_STACK_DEVELOPER, senior, entryHint, "Full-stack engineering role.");
        }
        if (JAVA_PATTERN.matcher(title).find() && (BACKEND_PATTERN.matcher(title).find() || lower.contains("developer") || lower.contains("engineer"))) {
            return result(DetailedRoleType.JAVA_DEVELOPER, senior, entryHint, "Java developer/engineer role.");
        }
        if (BACKEND_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.BACKEND_DEVELOPER, senior, entryHint, "Backend engineering role.");
        }
        if (FRONTEND_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.FRONTEND_DEVELOPER, senior, entryHint, "Frontend engineering role.");
        }
        if (MOBILE_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.MOBILE_DEVELOPER, senior, entryHint, "Mobile engineering role.");
        }
        if (DATA_ENG_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.DATA_ENGINEER, senior, entryHint, "Data engineering role.");
        }
        if (ML_ENG_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.MACHINE_LEARNING_ENGINEER, senior, entryHint, "Machine learning engineering role.");
        }
        if (AI_ENG_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.AI_ENGINEER, senior, entryHint, "AI engineering role.");
        }
        if (DEVOPS_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.DEVOPS_ENGINEER, senior, entryHint, "DevOps / SRE role.");
        }
        if (CLOUD_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.CLOUD_ENGINEER, senior, entryHint, "Cloud engineering role.");
        }
        if (SECURITY_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.SECURITY_ENGINEER, senior, entryHint, "Security engineering role.");
        }
        if (QA_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.QA_AUTOMATION_ENGINEER, senior, entryHint, "QA / automation / performance engineering role.");
        }
        if (PLATFORM_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.PLATFORM_ENGINEER, senior, entryHint, "Platform / infrastructure engineering role.");
        }
        if (CORE_SWE_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.SOFTWARE_ENGINEER, senior, entryHint, "Software engineering role.");
        }

        // 6. Support/ops/other non-engineering cues.
        if (SUPPORT_PATTERN.matcher(title).find()) {
            return result(DetailedRoleType.CUSTOMER_SUPPORT, senior, false, "Support / operations / coordinator role.");
        }
        if (lower.contains("operations") || lower.contains("strategy") || lower.contains("strategist")) {
            return result(DetailedRoleType.OPERATIONS, senior, false, "Operations / strategy role.");
        }

        // Never default unrecognized titles to SOFTWARE_ENGINEER.
        return result(DetailedRoleType.UNKNOWN, senior, false,
                "Title did not match a known engineering or non-engineering category.");
    }

    private static RoleClassification result(
            DetailedRoleType type,
            boolean senior,
            boolean entryHint,
            String reason
    ) {
        return new RoleClassification(type, type.family(), senior, entryHint, reason);
    }
}
