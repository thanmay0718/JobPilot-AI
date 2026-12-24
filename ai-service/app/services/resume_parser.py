import calendar
import re
from datetime import date
from typing import Optional

from app.schemas.resume_parse import (
    ConfidenceLevel,
    DetectedFormat,
    ExperienceDurationStatus,
    ParsedEducation,
    ParsedExperience,
    ParsedProject,
    ParsedResumeData,
    ParsedResumeResponse,
    ParsedSkill,
    SkillStatus,
)

SECTION_HEADERS = {
    "skills": re.compile(r"^(?:technical\s+)?skills(?:\s*&\s*tools)?$", re.I),
    "education": re.compile(r"^education(?:al\s+background)?$|^academics$", re.I),
    "experience": re.compile(r"^(?:work\s+)?experience$|^internships?$|^employment(?:\s+history)?$", re.I),
    "projects": re.compile(r"^(?:key\s+|academic\s+|personal\s+)?projects$", re.I),
    "other": re.compile(
        r"^(?:summary|profile|objective|certifications?|achievements?|awards?|publications?|extracurriculars?)$",
        re.I,
    ),
}

KNOWN_SKILLS: dict[str, str] = {
    "java": "Java",
    "python": "Python",
    "javascript": "JavaScript",
    "typescript": "TypeScript",
    "c++": "C++",
    "c#": "C#",
    "go": "Go",
    "golang": "Go",
    "sql": "SQL",
    "postgresql": "PostgreSQL",
    "postgres": "PostgreSQL",
    "mysql": "MySQL",
    "mongodb": "MongoDB",
    "redis": "Redis",
    "spring": "Spring",
    "spring boot": "Spring Boot",
    "fastapi": "FastAPI",
    "django": "Django",
    "flask": "Flask",
    "react": "React",
    "node.js": "Node.js",
    "nodejs": "Node.js",
    "docker": "Docker",
    "kubernetes": "Kubernetes",
    "aws": "AWS",
    "gcp": "GCP",
    "azure": "Azure",
    "git": "Git",
    "kafka": "Kafka",
    "rabbitmq": "RabbitMQ",
    "hibernate": "Hibernate",
    "jpa": "JPA",
    "rest": "REST",
    "graphql": "GraphQL",
    "linux": "Linux",
    "ci/cd": "CI/CD",
    "html": "HTML",
    "css": "CSS",
    "tailwind": "Tailwind CSS",
    "junit": "JUnit",
    "pytest": "pytest",
    "maven": "Maven",
    "gradle": "Gradle",
}

MONTHS = {
    "jan": 1, "january": 1,
    "feb": 2, "february": 2,
    "mar": 3, "march": 3,
    "apr": 4, "april": 4,
    "may": 5,
    "jun": 6, "june": 6,
    "jul": 7, "july": 7,
    "aug": 8, "august": 8,
    "sep": 9, "sept": 9, "september": 9,
    "oct": 10, "october": 10,
    "nov": 11, "november": 11,
    "dec": 12, "december": 12,
}

DATE_TOKEN = r"(?:(?:Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|Jun(?:e)?|Jul(?:y)?|Aug(?:ust)?|Sep(?:t(?:ember)?)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?)\s+\d{4}|\d{4}-\d{2}|\d{4})"
DATE_RANGE_RE = re.compile(
    rf"(?P<start>{DATE_TOKEN})\s*(?:-|–|—|to)\s*(?P<end>{DATE_TOKEN}|Present|Current|Ongoing)",
    re.I,
)
DEGREE_RE = re.compile(
    r"\b(B\.?Tech|B\.?E\.?|M\.?Tech|M\.?S\.?|B\.?Sc|M\.?Sc|BCA|MCA|MBA|Ph\.?D|Bachelor(?:'s)?|Master(?:'s)?|Diploma)\b",
    re.I,
)
GRADE_RE = re.compile(r"\b(?:CGPA|GPA|Percentage|Score)\s*[:\-]?\s*([0-9]+(?:\.[0-9]+)?(?:\s*/\s*[0-9]+(?:\.[0-9]+)?)?%?)", re.I)


def parse_resume_text(
    text: str,
    detected_format: DetectedFormat,
    parser_version: str,
    today: Optional[date] = None,
) -> ParsedResumeResponse:
    """Deterministically parse resume text into structured sections without fabricating missing fields."""
    ref_today = today or date.today()
    sections = _split_sections(text)
    warnings: list[str] = []

    skills = _parse_skills(sections.get("skills", []), text)
    educations = _parse_educations(sections.get("education", []))
    experiences = _parse_experiences(sections.get("experience", []), ref_today)
    projects = _parse_projects(sections.get("projects", []))

    total_months, duration_status = _compute_total_experience(experiences)

    if not skills:
        warnings.append("No structured skills section or recognized skills detected.")
    if not educations:
        warnings.append("No education section detected.")
    if not experiences:
        warnings.append("No work experience or internship section detected.")
    if not projects:
        warnings.append("No projects section detected.")
    if duration_status == ExperienceDurationStatus.PARTIAL:
        warnings.append("Some experience entries have incomplete dates; total duration is partial.")
    elif duration_status == ExperienceDurationStatus.UNKNOWN and experiences:
        warnings.append("Experience dates are missing or ambiguous; total duration could not be computed.")

    overall_confidence = _compute_overall_confidence(skills, educations, experiences, projects, duration_status)

    return ParsedResumeResponse(
        parserVersion=parser_version,
        detectedFormat=detected_format,
        overallConfidence=overall_confidence,
        warnings=warnings,
        parsedData=ParsedResumeData(
            skills=skills,
            educations=educations,
            experiences=experiences,
            totalExperienceMonths=total_months,
            experienceDurationStatus=duration_status,
            projects=projects,
        ),
    )


def _split_sections(text: str) -> dict[str, list[str]]:
    sections: dict[str, list[str]] = {"skills": [], "education": [], "experience": [], "projects": []}
    current: Optional[str] = None
    for raw_line in text.splitlines():
        line = raw_line.strip()
        if not line:
            continue
        cleaned = re.sub(r"[:\-_]+$", "", line).strip()
        matched_section: Optional[str] = None
        for sec_name, pattern in SECTION_HEADERS.items():
            if pattern.match(cleaned):
                matched_section = None if sec_name == "other" else sec_name
                current = matched_section
                break
        if matched_section is not None or SECTION_HEADERS["other"].match(cleaned):
            continue
        if current is not None:
            sections[current].append(line)
    return sections


def _parse_skills(skill_lines: list[str], full_text: str) -> list[ParsedSkill]:
    found: dict[str, ParsedSkill] = {}
    for line in skill_lines:
        body = re.sub(r"^[A-Za-z &/]+:\s*", "", line)
        for token in re.split(r"[,|•·;/]+", body):
            raw = token.strip(" .-•\t")
            if not raw or len(raw) > 45:
                continue
            key = raw.lower()
            if key in KNOWN_SKILLS:
                canonical = KNOWN_SKILLS[key]
                found[canonical.lower()] = ParsedSkill(
                    name=canonical,
                    normalizedName=canonical.lower(),
                    confidence=ConfidenceLevel.HIGH,
                    status=SkillStatus.CONFIRMED,
                )
            elif re.match(r"^[A-Za-z0-9][A-Za-z0-9+#.\- ]{0,30}$", raw):
                found.setdefault(
                    key,
                    ParsedSkill(
                        name=raw,
                        normalizedName=key,
                        confidence=ConfidenceLevel.MEDIUM,
                        status=SkillStatus.AMBIGUOUS,
                    ),
                )

    lower_text = full_text.lower()
    for alias, canonical in KNOWN_SKILLS.items():
        if canonical.lower() in found:
            continue
        if re.search(rf"(?<![A-Za-z0-9]){re.escape(alias)}(?![A-Za-z0-9])", lower_text):
            found[canonical.lower()] = ParsedSkill(
                name=canonical,
                normalizedName=canonical.lower(),
                confidence=ConfidenceLevel.MEDIUM,
                status=SkillStatus.CONFIRMED,
            )
    return list(found.values())


def _parse_educations(lines: list[str]) -> list[ParsedEducation]:
    if not lines:
        return []
    blocks = _group_entry_blocks(lines, DEGREE_RE, continuation_re=re.compile(rf"{DATE_RANGE_RE.pattern}|{GRADE_RE.pattern}", re.I))
    results: list[ParsedEducation] = []
    for block in blocks:
        joined = " | ".join(block)
        degree_match = DEGREE_RE.search(joined)
        degree = degree_match.group(1) if degree_match else None
        grade_match = GRADE_RE.search(joined)
        grade_text = grade_match.group(1).strip() if grade_match else None
        start_iso, end_iso, is_current, _ = _extract_date_range(joined, date.today())

        institution: Optional[str] = None
        field_of_study: Optional[str] = None
        for line in block:
            clean_line = DATE_RANGE_RE.sub("", line)
            clean_line = GRADE_RE.sub("", clean_line).strip(" ,|-•")
            if not clean_line:
                continue
            if re.search(r"\b(University|Institute|College|School|IIT|NIT|IIIT|BITS)\b", clean_line, re.I):
                institution = clean_line
            elif degree and degree.lower() in clean_line.lower():
                in_match = re.search(r"\bin\s+([A-Za-z &/]+)", clean_line, re.I)
                if in_match:
                    field_of_study = in_match.group(1).strip(" ,|-")
            elif institution is None and not DEGREE_RE.search(clean_line):
                institution = clean_line

        missing: list[str] = []
        if not institution:
            missing.append("institution")
        if not degree:
            missing.append("degree")
        if not start_iso:
            missing.append("startDate")
        if not end_iso and not is_current:
            missing.append("endDate")

        conf = ConfidenceLevel.HIGH if not missing else (ConfidenceLevel.MEDIUM if len(missing) <= 2 else ConfidenceLevel.LOW)
        results.append(
            ParsedEducation(
                institution=institution,
                degree=degree,
                fieldOfStudy=field_of_study,
                startDate=start_iso,
                endDate=end_iso,
                isCurrent=is_current,
                gradeText=grade_text,
                confidence=conf,
                missingFields=missing,
            )
        )
    return results


def _parse_experiences(lines: list[str], ref_today: date) -> list[ParsedExperience]:
    if not lines:
        return []
    blocks = _group_entry_blocks(lines, DATE_RANGE_RE)
    results: list[ParsedExperience] = []
    for block in blocks:
        header = block[0]
        joined = "\n".join(block)
        start_iso, end_iso, is_current, duration_months = _extract_date_range(joined, ref_today)

        header_no_dates = DATE_RANGE_RE.sub("", header).strip(" ,|-–—•")
        title: Optional[str] = None
        company: Optional[str] = None
        if " at " in header_no_dates.lower():
            parts = re.split(r"\s+at\s+", header_no_dates, maxsplit=1, flags=re.I)
            title = parts[0].strip() or None
            company = parts[1].strip() or None
        elif "|" in header_no_dates:
            parts = [p.strip() for p in header_no_dates.split("|") if p.strip()]
            title = parts[0] if len(parts) >= 1 else None
            company = parts[1] if len(parts) >= 2 else None
        elif " - " in header_no_dates:
            parts = [p.strip() for p in header_no_dates.split(" - ", 1) if p.strip()]
            title = parts[0] if len(parts) >= 1 else None
            company = parts[1] if len(parts) >= 2 else None
        elif header_no_dates:
            title = header_no_dates

        employment_type = "INTERNSHIP" if re.search(r"\bintern(?:ship)?\b", joined, re.I) else (
            "FULL_TIME" if title and company else "UNKNOWN"
        )
        bullets = [re.sub(r"^[•\-*]\s*", "", b).strip() for b in block[1:] if b.strip()]
        description = " ".join(bullets)[:500] if bullets else None

        missing: list[str] = []
        if not company:
            missing.append("company")
        if not title:
            missing.append("title")
        if not start_iso:
            missing.append("startDate")
        if not end_iso and not is_current:
            missing.append("endDate")
        if duration_months is None:
            missing.append("durationMonths")

        conf = ConfidenceLevel.HIGH if not missing else (ConfidenceLevel.MEDIUM if len(missing) <= 2 else ConfidenceLevel.LOW)
        results.append(
            ParsedExperience(
                company=company,
                title=title,
                employmentType=employment_type,
                location=None,
                startDate=start_iso,
                endDate=end_iso,
                isCurrent=is_current,
                durationMonths=duration_months,
                descriptionSummary=description,
                confidence=conf,
                missingFields=missing,
            )
        )
    return results


def _parse_projects(lines: list[str]) -> list[ParsedProject]:
    if not lines:
        return []
    blocks: list[list[str]] = []
    current: list[str] = []
    for line in lines:
        is_bullet = line.startswith(("•", "-", "*"))
        if not is_bullet and current and any(l.startswith(("•", "-", "*")) for l in current):
            blocks.append(current)
            current = [line]
        else:
            current.append(line)
    if current:
        blocks.append(current)

    results: list[ParsedProject] = []
    for block in blocks:
        header = block[0].lstrip("•-* ").strip()
        start_iso, end_iso, _, _ = _extract_date_range(" ".join(block), date.today())
        header_clean = DATE_RANGE_RE.sub("", header).strip(" |,-")

        title = header_clean
        tech_stack: list[str] = []
        if "|" in header_clean:
            parts = [p.strip() for p in header_clean.split("|", 1)]
            title = parts[0]
            tech_stack = [t.strip() for t in re.split(r"[,/]", parts[1]) if t.strip()]

        bullets = [re.sub(r"^[•\-*]\s*", "", b).strip() for b in block[1:] if b.strip()]
        summary = " ".join(bullets)[:500] if bullets else None

        missing: list[str] = []
        if not title:
            missing.append("title")
        if not summary:
            missing.append("summary")
        if not tech_stack:
            missing.append("techStack")

        conf = ConfidenceLevel.HIGH if not missing else (ConfidenceLevel.MEDIUM if title else ConfidenceLevel.LOW)
        results.append(
            ParsedProject(
                title=title or None,
                summary=summary,
                techStack=tech_stack,
                startDate=start_iso,
                endDate=end_iso,
                confidence=conf,
                missingFields=missing,
            )
        )
    return results


def _group_entry_blocks(
    lines: list[str],
    boundary_re: re.Pattern[str],
    continuation_re: Optional[re.Pattern[str]] = None,
) -> list[list[str]]:
    blocks: list[list[str]] = []
    current: list[str] = []
    for line in lines:
        is_bullet = line.startswith(("•", "-", "*"))
        is_continuation = continuation_re is not None and bool(continuation_re.search(line))
        if not is_bullet and not is_continuation and current:
            current_has_boundary = any(boundary_re.search(l) for l in current)
            current_has_bullets = any(l.startswith(("•", "-", "*")) for l in current)
            if current_has_bullets or (current_has_boundary and not boundary_re.search(line)):
                blocks.append(current)
                current = [line]
                continue
        current.append(line)
    if current:
        blocks.append(current)
    return blocks


def _extract_date_range(text: str, ref_today: date) -> tuple[Optional[str], Optional[str], Optional[bool], Optional[int]]:
    match = DATE_RANGE_RE.search(text)
    if not match:
        return None, None, None, None
    start_dt, start_precise = _parse_date_token(match.group("start"), is_end=False)
    end_raw = match.group("end").strip()
    is_current = end_raw.lower() in ("present", "current", "ongoing")
    if is_current:
        end_dt, end_precise = ref_today, True
        end_iso = None
    else:
        end_dt, end_precise = _parse_date_token(end_raw, is_end=True)
        end_iso = end_dt.isoformat() if end_dt else None

    start_iso = start_dt.isoformat() if start_dt else None
    duration_months: Optional[int] = None
    if start_dt and end_dt and start_precise and end_precise and end_dt >= start_dt:
        months = (end_dt.year - start_dt.year) * 12 + (end_dt.month - start_dt.month) + 1
        duration_months = max(1, months)
    return start_iso, end_iso, is_current, duration_months


def _parse_date_token(token: str, is_end: bool) -> tuple[Optional[date], bool]:
    t = token.strip()
    ym = re.match(r"^(\d{4})-(\d{2})$", t)
    if ym:
        y, m = int(ym.group(1)), int(ym.group(2))
        if 1 <= m <= 12:
            day = calendar.monthrange(y, m)[1] if is_end else 1
            return date(y, m, day), True
    my = re.match(r"^([A-Za-z]+)\s+(\d{4})$", t)
    if my:
        m = MONTHS.get(my.group(1).lower())
        y = int(my.group(2))
        if m:
            day = calendar.monthrange(y, m)[1] if is_end else 1
            return date(y, m, day), True
    y_only = re.match(r"^(\d{4})$", t)
    if y_only:
        y = int(y_only.group(1))
        return date(y, 12 if is_end else 1, 31 if is_end else 1), False
    return None, False


def _compute_total_experience(experiences: list[ParsedExperience]) -> tuple[Optional[int], ExperienceDurationStatus]:
    if not experiences:
        return None, ExperienceDurationStatus.UNKNOWN
    known = [e.durationMonths for e in experiences if e.durationMonths is not None]
    if not known:
        return None, ExperienceDurationStatus.UNKNOWN
    if len(known) == len(experiences):
        return sum(known), ExperienceDurationStatus.COMPUTED
    return sum(known), ExperienceDurationStatus.PARTIAL


def _compute_overall_confidence(
    skills: list[ParsedSkill],
    educations: list[ParsedEducation],
    experiences: list[ParsedExperience],
    projects: list[ParsedProject],
    duration_status: ExperienceDurationStatus,
) -> ConfidenceLevel:
    populated = sum(1 for s in (skills, educations, experiences, projects) if s)
    if populated >= 3 and duration_status != ExperienceDurationStatus.UNKNOWN:
        return ConfidenceLevel.HIGH
    if populated >= 2:
        return ConfidenceLevel.MEDIUM
    return ConfidenceLevel.LOW
