from app.schemas.matching import (
    ConfidenceLevel,
    FitStatus,
    MatchCandidateInput,
    MatchJobInput,
    MatchLocationInput,
    MatchScoreRequest,
)
from app.services.matching_engine import ALGORITHM_VERSION, normalize_skill, score_match


def test_skill_normalization_aliases():
    assert normalize_skill("Postgres") == "postgresql"
    assert normalize_skill("NodeJS") == "node.js"
    assert normalize_skill("SpringBoot") == "spring boot"
    assert normalize_skill("k8s") == "kubernetes"
    assert normalize_skill("golang") == "go"
    assert normalize_skill("  React.js  ") == "react"


def test_required_and_preferred_skills_role_exp_location_full_match():
    req = MatchScoreRequest(
        candidate=MatchCandidateInput(
            skills=["Java", "SpringBoot", "Postgres", "Docker"],
            totalExperienceMonths=24,
            experienceDurationStatus="ESTIMATED",
            resumeConfidence="HIGH",
            graduationYear=2024,
            preferredRoles=["JAVA_BACKEND_DEVELOPER"],
            preferredLocations=["Bangalore"],
            remotePreference="HYBRID_OK",
            hasParsedResume=True,
        ),
        job=MatchJobInput(
            title="Java Backend Developer",
            roleCategory="JAVA_BACKEND_DEVELOPER",
            requiredSkills=["Java", "Spring Boot", "PostgreSQL"],
            preferredSkills=["Docker", "Kubernetes"],
            experienceMinYears=1.0,
            experienceMaxYears=3.0,
            graduationYearMin=2023,
            graduationYearMax=2026,
            workMode="HYBRID",
            locations=[MatchLocationInput(city="Bengaluru", state="Karnataka", countryCode="IN", remote=False)],
        ),
    )

    res = score_match(req)
    assert res.algorithmVersion == ALGORITHM_VERSION
    assert res.skills.matchedRequired == ["Java", "PostgreSQL", "Spring Boot"]
    assert res.skills.missingRequired == []
    assert res.skills.matchedPreferred == ["Docker"]
    assert res.skills.missingPreferred == ["Kubernetes"]
    assert res.skillMatchScore == 90.0  # (3/3 * 0.8 + 1/2 * 0.2) * 100
    assert res.roleRelevanceScore == 100.0
    assert res.experienceFit == FitStatus.MATCHED
    assert res.locationFit == FitStatus.MATCHED
    assert res.workModeFit == FitStatus.MATCHED
    assert res.graduationFit == FitStatus.MATCHED
    assert res.dataCompletenessScore == 100.0
    assert res.confidenceLevel == ConfidenceLevel.HIGH
    assert 0.0 <= res.matchScore <= 100.0
    assert "Kubernetes" in res.missingSkillsSummary
    assert "does not prove lack of capability" in res.missingSkillsSummary

    # Deterministic check
    res2 = score_match(req)
    assert res.model_dump() == res2.model_dump()


def test_missing_data_sets_unknown_and_low_confidence_without_fabrication():
    req = MatchScoreRequest(
        candidate=MatchCandidateInput(
            skills=[],
            totalExperienceMonths=None,
            experienceDurationStatus="UNKNOWN",
            resumeConfidence="UNKNOWN",
            preferredRoles=[],
            preferredLocations=[],
            hasParsedResume=False,
        ),
        job=MatchJobInput(
            title="Software Engineer",
            roleCategory=None,
            requiredSkills=[],
            preferredSkills=[],
            experienceMinYears=None,
            experienceMaxYears=None,
            workMode="UNSPECIFIED",
            locations=[],
        ),
    )

    res = score_match(req)
    assert res.matchScore == 0.0
    assert res.dataCompletenessScore == 0.0
    assert res.confidenceLevel == ConfidenceLevel.LOW
    assert res.experienceFit == FitStatus.UNKNOWN
    assert res.locationFit == FitStatus.UNKNOWN
    assert res.workModeFit == FitStatus.UNKNOWN
    assert "JOB_SKILLS_UNSPECIFIED" in res.unknownData
    assert "CANDIDATE_RESUME_NOT_PARSED" in res.unknownData
    assert "JOB_EXPERIENCE_UNSPECIFIED" in res.unknownData
    assert "LOW confidence" in res.summary


def test_experience_mismatch_and_remote_only_compatibility():
    req = MatchScoreRequest(
        candidate=MatchCandidateInput(
            skills=["Python"],
            totalExperienceMonths=6,
            experienceDurationStatus="ESTIMATED",
            resumeConfidence="MEDIUM",
            preferredRoles=["SDE_SOFTWARE_ENGINEER"],
            preferredLocations=["Pune"],
            remotePreference="REMOTE_ONLY",
            hasParsedResume=True,
        ),
        job=MatchJobInput(
            title="Senior Software Engineer",
            roleCategory="SDE_SOFTWARE_ENGINEER",
            requiredSkills=["Python", "FastAPI", "Redis"],
            preferredSkills=[],
            experienceMinYears=4.0,
            experienceMaxYears=7.0,
            workMode="ONSITE",
            locations=[MatchLocationInput(city="Mumbai", countryCode="IN", remote=False)],
        ),
    )

    res = score_match(req)
    assert res.experienceFit == FitStatus.MISMATCH
    assert res.locationFit == FitStatus.MISMATCH
    assert res.workModeFit == FitStatus.MISMATCH
    assert res.skills.matchedRequired == ["Python"]
    assert res.skills.missingRequired == ["FastAPI", "Redis"]
    assert 0.0 <= res.matchScore <= 100.0


def test_backend_remote_preference_hybrid_and_unknown_work_mode():
    hybrid_req = MatchScoreRequest(
        candidate=MatchCandidateInput(
            skills=["Java", "Spring Boot", "PostgreSQL"],
            totalExperienceMonths=0,
            experienceDurationStatus="ESTIMATED",
            resumeConfidence="HIGH",
            preferredRoles=["JAVA_BACKEND_DEVELOPER"],
            preferredLocations=["Hyderabad"],
            remotePreference="HYBRID",
            hasParsedResume=True,
        ),
        job=MatchJobInput(
            title="Java Backend Developer",
            roleCategory="JAVA_BACKEND_DEVELOPER",
            requiredSkills=["Java", "Spring Boot", "PostgreSQL"],
            preferredSkills=[],
            experienceMinYears=0.0,
            experienceMaxYears=2.0,
            workMode="HYBRID",
            locations=[MatchLocationInput(city="Hyderabad", countryCode="IN", remote=False)],
        ),
    )
    res_hybrid = score_match(hybrid_req)
    assert res_hybrid.workModeFit == FitStatus.MATCHED
    assert res_hybrid.locationFit == FitStatus.MATCHED
    assert res_hybrid.unknownData == []

    # Unrecognized work mode preference is flagged in unknownData instead of silently ignored.
    unknown_wm_req = hybrid_req.model_copy(
        update={"candidate": hybrid_req.candidate.model_copy(update={"remotePreference": "INVALID_MODE"})}
    )
    res_unknown = score_match(unknown_wm_req)
    assert res_unknown.workModeFit == FitStatus.UNKNOWN
    assert "CANDIDATE_WORK_MODE_UNKNOWN" in res_unknown.unknownData


def test_duplicate_skills_and_aliases_are_deduplicated_and_not_double_counted():
    req = MatchScoreRequest(
        candidate=MatchCandidateInput(
            skills=["Java", "Spring Boot", "REST APIs", "PostgreSQL", "ReactJS"],
            totalExperienceMonths=0,
            experienceDurationStatus="ESTIMATED",
            resumeConfidence="HIGH",
            preferredRoles=["JAVA_BACKEND_DEVELOPER"],
            preferredLocations=["Bengaluru"],
            remotePreference="ANY",
            hasParsedResume=True,
        ),
        job=MatchJobInput(
            title="Java Backend Developer",
            roleCategory="JAVA_BACKEND_DEVELOPER",
            requiredSkills=["Java", "Core Java", "SpringBoot", "Spring Boot", "Postgres", "PostgreSQL", "RESTful", "REST API"],
            preferredSkills=["React.js", "ReactJS", "Java", "Docker"],
            experienceMinYears=0.0,
            experienceMaxYears=2.0,
            workMode="HYBRID",
            locations=[MatchLocationInput(city="Bangalore", countryCode="IN", remote=False)],
        ),
    )
    res = score_match(req)
    assert len(res.skills.matchedRequired) == 4
    assert res.skills.missingRequired == []
    assert len(res.skills.matchedPreferred) == 1
    assert res.skills.missingPreferred == ["Docker"]
    assert res.skillMatchScore == 90.0  # (4/4 * 0.8 + 1/2 * 0.2) * 100
    assert res.matchScore == 94.5  # 90*0.55 + 100*0.20 + 100*0.15 + 100*0.10


def test_resume_without_identifiable_skills_sets_low_confidence_and_unknown_skills():
    req = MatchScoreRequest(
        candidate=MatchCandidateInput(
            skills=[],
            totalExperienceMonths=0,
            experienceDurationStatus="ESTIMATED",
            resumeConfidence="LOW",
            preferredRoles=["JAVA_BACKEND_DEVELOPER"],
            preferredLocations=["Hyderabad"],
            remotePreference="ANY",
            hasParsedResume=True,
        ),
        job=MatchJobInput(
            title="Java Backend Developer",
            roleCategory="JAVA_BACKEND_DEVELOPER",
            requiredSkills=["Java", "Spring Boot", "PostgreSQL"],
            preferredSkills=["Git"],
            experienceMinYears=0.0,
            experienceMaxYears=2.0,
            workMode="HYBRID",
            locations=[MatchLocationInput(city="Hyderabad", countryCode="IN", remote=False)],
        ),
    )
    res = score_match(req)
    assert res.dataCompletenessScore == 45.0
    assert res.confidenceLevel == ConfidenceLevel.LOW
    assert "CANDIDATE_SKILLS_UNSPECIFIED" in res.unknownData
    assert res.skills.missingRequired == ["Java", "PostgreSQL", "Spring Boot"]
    skills_factor = next(f for f in res.factors if f.factor == "SKILLS")
    assert skills_factor.status == FitStatus.UNKNOWN
    assert skills_factor.score is None


def test_location_aliases_and_strict_skill_disambiguation():
    req = MatchScoreRequest(
        candidate=MatchCandidateInput(
            skills=["Java", "React", "SQL", "Spring Boot"],
            totalExperienceMonths=0,
            experienceDurationStatus="ESTIMATED",
            resumeConfidence="HIGH",
            preferredRoles=["SDE_SOFTWARE_ENGINEER"],
            preferredLocations=["Vizag", "Secunderabad", "Gurgaon"],
            remotePreference="ANY",
            hasParsedResume=True,
        ),
        job=MatchJobInput(
            title="Software Engineer",
            roleCategory="SDE_SOFTWARE_ENGINEER",
            requiredSkills=["JavaScript", "React Native", "PostgreSQL", "Spring"],
            preferredSkills=[],
            experienceMinYears=0.0,
            experienceMaxYears=2.0,
            workMode="ONSITE",
            locations=[
                MatchLocationInput(city="Visakhapatnam", countryCode="IN", remote=False),
                MatchLocationInput(city="Hyderabad", countryCode="IN", remote=False),
                MatchLocationInput(city="Gurugram", countryCode="IN", remote=False),
            ],
        ),
    )
    res = score_match(req)
    assert res.locationFit == FitStatus.MATCHED
    assert res.skills.matchedRequired == []
    assert sorted(res.skills.missingRequired) == ["JavaScript", "PostgreSQL", "React Native", "Spring"]
    assert res.skillMatchScore == 0.0
