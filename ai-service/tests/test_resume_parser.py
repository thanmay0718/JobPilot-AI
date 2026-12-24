from datetime import date

from app.schemas.resume_parse import ConfidenceLevel, DetectedFormat, ExperienceDurationStatus
from app.services.resume_parser import parse_resume_text


def test_parses_complete_synthetic_resume_without_fabrication():
    text = """
    Synthetic Candidate
    Skills
    Java, Spring Boot, PostgreSQL, Docker, CustomFrameworkX

    Education
    National Institute of Technology
    B.Tech in Computer Science
    Aug 2021 - May 2025
    CGPA: 8.9/10

    Work Experience
    Software Engineering Intern at Acme Tech
    May 2024 - Jul 2024
    - Built REST APIs with Java and Spring Boot.
    Backend Developer | Beta Systems
    Aug 2024 - Dec 2024
    - Implemented PostgreSQL migrations and Docker builds.

    Projects
    PlacementPilot | Python, FastAPI, PostgreSQL
    - Built an automated job matching prototype.
    """

    result = parse_resume_text(text, DetectedFormat.PDF, "1.0.0", today=date(2026, 12, 24))

    assert result.parserVersion == "1.0.0"
    assert result.detectedFormat == DetectedFormat.PDF
    assert result.overallConfidence == ConfidenceLevel.HIGH

    skill_names = {s.name for s in result.parsedData.skills}
    assert {"Java", "Spring Boot", "PostgreSQL", "Docker", "CustomFrameworkX"}.issubset(skill_names)

    assert len(result.parsedData.educations) == 1
    edu = result.parsedData.educations[0]
    assert edu.institution == "National Institute of Technology"
    assert edu.degree == "B.Tech"
    assert edu.fieldOfStudy == "Computer Science"
    assert edu.startDate == "2021-08-01"
    assert edu.endDate == "2025-05-31"
    assert edu.gradeText == "8.9/10"

    assert len(result.parsedData.experiences) == 2
    assert result.parsedData.experiences[0].employmentType == "INTERNSHIP"
    assert result.parsedData.experiences[0].durationMonths == 3
    assert result.parsedData.experiences[1].employmentType == "FULL_TIME"
    assert result.parsedData.experiences[1].durationMonths == 5
    assert result.parsedData.totalExperienceMonths == 8
    assert result.parsedData.experienceDurationStatus == ExperienceDurationStatus.COMPUTED

    assert len(result.parsedData.projects) == 1
    proj = result.parsedData.projects[0]
    assert proj.title == "PlacementPilot"
    assert proj.techStack == ["Python", "FastAPI", "PostgreSQL"]


def test_missing_and_ambiguous_fields_are_not_fabricated():
    text = """
    Education
    Bachelor of Technology

    Experience
    Software Engineer at UnknownCorp
    2023 - 2024
    - Worked on backend services.
    """

    result = parse_resume_text(text, DetectedFormat.DOCX, "1.0.0", today=date(2026, 12, 24))

    edu = result.parsedData.educations[0]
    assert edu.institution is None
    assert "institution" in edu.missingFields
    assert "startDate" in edu.missingFields

    exp = result.parsedData.experiences[0]
    assert exp.company == "UnknownCorp"
    # Year-only dates are imprecise, so durationMonths must not be fabricated
    assert exp.durationMonths is None
    assert "durationMonths" in exp.missingFields
    assert result.parsedData.totalExperienceMonths is None
    assert result.parsedData.experienceDurationStatus == ExperienceDurationStatus.UNKNOWN
