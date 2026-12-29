import re
from typing import Optional

from app.schemas.matching import (
    ConfidenceLevel,
    FactorResult,
    FitStatus,
    MatchCandidateInput,
    MatchJobInput,
    MatchScoreRequest,
    MatchScoreResponse,
    SkillComparison,
)

ALGORITHM_VERSION = "v1.0.0-deterministic"

# Factor weights summing to 100.
WEIGHT_SKILLS = 55.0
WEIGHT_ROLE = 20.0
WEIGHT_EXPERIENCE = 15.0
WEIGHT_LOCATION_WORK_MODE = 10.0

SKILL_ALIASES: dict[str, str] = {
    "js": "javascript",
    "ecmascript": "javascript",
    "ts": "typescript",
    "node": "node.js",
    "nodejs": "node.js",
    "reactjs": "react",
    "react.js": "react",
    "golang": "go",
    "postgres": "postgresql",
    "psql": "postgresql",
    "springboot": "spring boot",
    "spring-boot": "spring boot",
    "k8s": "kubernetes",
    "py": "python",
    "python3": "python",
    "mongo": "mongodb",
    "aws cloud": "aws",
    "amazon web services": "aws",
    "google cloud": "gcp",
    "microsoft azure": "azure",
    "cicd": "ci/cd",
    "ci-cd": "ci/cd",
    "restful": "rest",
    "rest api": "rest",
    "rest apis": "rest",
    "cpp": "c++",
    "csharp": "c#",
    "tailwind": "tailwind css",
    "tailwindcss": "tailwind css",
    "java ee": "java",
    "core java": "java",
    "spring framework": "spring",
}

CITY_ALIASES: dict[str, str] = {
    "bangalore": "bengaluru",
    "blr": "bengaluru",
    "gurgaon": "gurugram",
    "bombay": "mumbai",
    "trivandrum": "thiruvananthapuram",
    "mysore": "mysuru",
    "mangalore": "mangaluru",
    "calcutta": "kolkata",
    "madras": "chennai",
    "hyd": "hyderabad",
    "secunderabad": "hyderabad",
    "vizag": "visakhapatnam",
}

ROLE_KEYWORDS: dict[str, tuple[str, ...]] = {
    "SDE_SOFTWARE_ENGINEER": ("software engineer", "sde", "software developer", "swe", "engineer"),
    "JAVA_BACKEND_DEVELOPER": ("java", "backend", "spring", "back-end", "back end", "api"),
    "FULL_STACK_DEVELOPER": ("full stack", "fullstack", "full-stack", "frontend", "backend"),
    "SOFTWARE_ENGINEERING_INTERN": ("intern", "internship", "trainee", "apprentice"),
    "GRADUATE_ENGINEER_TRAINEE": ("graduate", "fresher", "get", "entry level", "entry-level", "trainee"),
}


def normalize_skill(raw: str) -> str:
    """Normalize a skill name deterministically for comparison."""
    cleaned = re.sub(r"\s+", " ", raw.strip().lower())
    return SKILL_ALIASES.get(cleaned, cleaned)


def _normalize_skill_map(values: list[str]) -> dict[str, str]:
    """Return mapping of normalized_key -> display_label preserving deterministic order."""
    out: dict[str, str] = {}
    for item in values:
        if not item or not item.strip():
            continue
        key = normalize_skill(item)
        if key not in out:
            out[key] = item.strip()
    return out


def _normalize_city(raw: Optional[str]) -> Optional[str]:
    if not raw or not raw.strip():
        return None
    lower = re.sub(r"\s+", " ", raw.strip().lower())
    return CITY_ALIASES.get(lower, lower)


def score_match(request: MatchScoreRequest) -> MatchScoreResponse:
    """Compute a deterministic, explainable resume-to-job match score without fabricating missing data."""
    candidate = request.candidate
    job = request.job
    unknown_data: list[str] = []

    if not candidate.hasParsedResume:
        unknown_data.append("CANDIDATE_RESUME_NOT_PARSED")
    if candidate.resumeConfidence.upper() in {"LOW", "UNKNOWN"}:
        unknown_data.append(f"RESUME_CONFIDENCE_{candidate.resumeConfidence.upper()}")

    skill_comp, skill_factor = _evaluate_skills(candidate, job, unknown_data)
    role_factor = _evaluate_role(candidate, job, unknown_data)
    exp_fit, exp_factor = _evaluate_experience(candidate, job, unknown_data)
    loc_fit, wm_fit, loc_wm_factor = _evaluate_location_and_work_mode(candidate, job, unknown_data)
    grad_fit, grad_note = _evaluate_graduation(candidate, job, unknown_data)

    factors = [skill_factor, role_factor, exp_factor, loc_wm_factor]

    known_weight = sum(f.weight for f in factors if f.score is not None)
    if known_weight > 0:
        weighted_sum = sum(f.weight * (f.score or 0.0) for f in factors if f.score is not None)
        match_score = round(max(0.0, min(100.0, weighted_sum / known_weight)), 2)
    else:
        match_score = 0.0

    data_completeness = round(max(0.0, min(100.0, known_weight)), 2)
    skill_score_value = round(skill_factor.score, 2) if skill_factor.score is not None else 0.0
    role_score_value = round(role_factor.score, 2) if role_factor.score is not None else 0.0

    resume_conf_upper = candidate.resumeConfidence.upper()
    if data_completeness >= 85.0 and resume_conf_upper not in {"LOW", "UNKNOWN"}:
        confidence = ConfidenceLevel.HIGH
    elif data_completeness >= 55.0:
        confidence = ConfidenceLevel.MEDIUM
    else:
        confidence = ConfidenceLevel.LOW

    matched_skills_summary = _build_matched_skills_summary(skill_comp)
    missing_skills_summary = _build_missing_skills_summary(skill_comp, unknown_data)
    eligibility_notes = _build_eligibility_notes(exp_fit, loc_fit, wm_fit, grad_fit, grad_note, unknown_data)
    summary = _build_summary(match_score, confidence, data_completeness, skill_comp, factors, unknown_data)

    return MatchScoreResponse(
        algorithmVersion=ALGORITHM_VERSION,
        matchScore=match_score,
        skillMatchScore=skill_score_value,
        roleRelevanceScore=role_score_value,
        dataCompletenessScore=data_completeness,
        confidenceLevel=confidence,
        experienceFit=exp_fit,
        locationFit=loc_fit,
        workModeFit=wm_fit,
        graduationFit=grad_fit,
        skills=skill_comp,
        factors=factors,
        unknownData=sorted(set(unknown_data)),
        summary=summary,
        matchedSkillsSummary=matched_skills_summary,
        missingSkillsSummary=missing_skills_summary,
        eligibilityNotes=eligibility_notes,
    )


def _evaluate_skills(
    candidate: MatchCandidateInput,
    job: MatchJobInput,
    unknown_data: list[str],
) -> tuple[SkillComparison, FactorResult]:
    cand_map = _normalize_skill_map(candidate.skills)
    req_map = _normalize_skill_map(job.requiredSkills)
    pref_map = _normalize_skill_map(job.preferredSkills)
    # Remove any skill from preferred that is already required to avoid double counting.
    for k in list(req_map.keys()):
        pref_map.pop(k, None)

    if not req_map and not pref_map:
        unknown_data.append("JOB_SKILLS_UNSPECIFIED")
        return SkillComparison(), FactorResult(
            factor="SKILLS",
            weight=WEIGHT_SKILLS,
            status=FitStatus.UNKNOWN,
            score=None,
            note="Job listing does not specify structured required or preferred skills.",
        )

    matched_req = sorted(v for k, v in req_map.items() if k in cand_map)
    missing_req = sorted(v for k, v in req_map.items() if k not in cand_map)
    matched_pref = sorted(v for k, v in pref_map.items() if k in cand_map)
    missing_pref = sorted(v for k, v in pref_map.items() if k not in cand_map)
    comp = SkillComparison(
        matchedRequired=matched_req,
        missingRequired=missing_req,
        matchedPreferred=matched_pref,
        missingPreferred=missing_pref,
    )

    if not cand_map:
        unknown_data.append("CANDIDATE_SKILLS_UNSPECIFIED")
        return comp, FactorResult(
            factor="SKILLS",
            weight=WEIGHT_SKILLS,
            status=FitStatus.UNKNOWN,
            score=None,
            note="No skills were found in the candidate's parsed resume or profile.",
        )

    req_ratio = len(matched_req) / len(req_map) if req_map else None
    pref_ratio = len(matched_pref) / len(pref_map) if pref_map else None

    if req_ratio is not None and pref_ratio is not None:
        score = (req_ratio * 0.8 + pref_ratio * 0.2) * 100.0
    elif req_ratio is not None:
        score = req_ratio * 100.0
    else:
        score = (pref_ratio or 0.0) * 100.0

    score = round(max(0.0, min(100.0, score)), 2)
    if score >= 80.0:
        status = FitStatus.MATCHED
    elif score >= 40.0:
        status = FitStatus.PARTIAL
    else:
        status = FitStatus.MISMATCH

    parts = []
    if req_map:
        parts.append(f"{len(matched_req)}/{len(req_map)} required")
    if pref_map:
        parts.append(f"{len(matched_pref)}/{len(pref_map)} preferred")
    note = f"Matched {', '.join(parts)} structured job skills."
    return comp, FactorResult(
        factor="SKILLS",
        weight=WEIGHT_SKILLS,
        status=status,
        score=score,
        note=note,
    )


def _evaluate_role(
    candidate: MatchCandidateInput,
    job: MatchJobInput,
    unknown_data: list[str],
) -> FactorResult:
    pref_roles = [r.strip().upper() for r in candidate.preferredRoles if r and r.strip()]
    job_role = job.roleCategory.strip().upper() if job.roleCategory and job.roleCategory.strip() else None

    if not pref_roles:
        unknown_data.append("CANDIDATE_PREFERRED_ROLES_UNSPECIFIED")
        return FactorResult(
            factor="ROLE",
            weight=WEIGHT_ROLE,
            status=FitStatus.UNKNOWN,
            score=None,
            note="Candidate preferred roles are not specified.",
        )
    if not job_role:
        unknown_data.append("JOB_ROLE_CATEGORY_UNSPECIFIED")
        return FactorResult(
            factor="ROLE",
            weight=WEIGHT_ROLE,
            status=FitStatus.UNKNOWN,
            score=None,
            note="Job role category is not specified.",
        )

    if job_role in pref_roles:
        return FactorResult(
            factor="ROLE",
            weight=WEIGHT_ROLE,
            status=FitStatus.MATCHED,
            score=100.0,
            note=f"Job role category ({job_role}) matches candidate preferred roles.",
        )

    title_lower = (job.title or "").lower()
    for role in pref_roles:
        keywords = ROLE_KEYWORDS.get(role, ())
        if keywords and any(kw in title_lower for kw in keywords):
            return FactorResult(
                factor="ROLE",
                weight=WEIGHT_ROLE,
                status=FitStatus.PARTIAL,
                score=65.0,
                note=f"Job title shows partial alignment with preferred role ({role}).",
            )

    return FactorResult(
        factor="ROLE",
        weight=WEIGHT_ROLE,
        status=FitStatus.MISMATCH,
        score=20.0,
        note=f"Job role category ({job_role}) does not directly match candidate preferred roles.",
    )


def _evaluate_experience(
    candidate: MatchCandidateInput,
    job: MatchJobInput,
    unknown_data: list[str],
) -> tuple[FitStatus, FactorResult]:
    has_job_exp = job.experienceMinYears is not None or job.experienceMaxYears is not None
    if not has_job_exp:
        unknown_data.append("JOB_EXPERIENCE_UNSPECIFIED")
        return FitStatus.UNKNOWN, FactorResult(
            factor="EXPERIENCE",
            weight=WEIGHT_EXPERIENCE,
            status=FitStatus.UNKNOWN,
            score=None,
            note="Job listing does not specify experience range.",
        )

    if candidate.totalExperienceMonths is None or candidate.experienceDurationStatus.upper() == "UNKNOWN":
        unknown_data.append("CANDIDATE_EXPERIENCE_UNKNOWN")
        return FitStatus.UNKNOWN, FactorResult(
            factor="EXPERIENCE",
            weight=WEIGHT_EXPERIENCE,
            status=FitStatus.UNKNOWN,
            score=None,
            note="Candidate experience duration could not be reliably determined from resume.",
        )

    cand_years = candidate.totalExperienceMonths / 12.0
    min_y = job.experienceMinYears if job.experienceMinYears is not None else 0.0
    max_y = job.experienceMaxYears

    if cand_years >= min_y and (max_y is None or cand_years <= max_y):
        return FitStatus.MATCHED, FactorResult(
            factor="EXPERIENCE",
            weight=WEIGHT_EXPERIENCE,
            status=FitStatus.MATCHED,
            score=100.0,
            note=f"Estimated experience ({cand_years:.1f} yrs) is within the job range.",
        )

    if cand_years < min_y:
        gap = min_y - cand_years
        if gap <= 1.0:
            score = round(max(50.0, 100.0 - gap * 40.0), 2)
            return FitStatus.PARTIAL, FactorResult(
                factor="EXPERIENCE",
                weight=WEIGHT_EXPERIENCE,
                status=FitStatus.PARTIAL,
                score=score,
                note=f"Estimated experience ({cand_years:.1f} yrs) is slightly below minimum ({min_y:.1f} yrs).",
            )
        return FitStatus.MISMATCH, FactorResult(
            factor="EXPERIENCE",
            weight=WEIGHT_EXPERIENCE,
            status=FitStatus.MISMATCH,
            score=20.0,
            note=f"Estimated experience ({cand_years:.1f} yrs) is below minimum ({min_y:.1f} yrs).",
        )

    # Above max_y
    return FitStatus.PARTIAL, FactorResult(
        factor="EXPERIENCE",
        weight=WEIGHT_EXPERIENCE,
        status=FitStatus.PARTIAL,
        score=70.0,
        note=f"Estimated experience ({cand_years:.1f} yrs) exceeds the listed upper bound ({max_y:.1f} yrs).",
    )


def _evaluate_location_and_work_mode(
    candidate: MatchCandidateInput,
    job: MatchJobInput,
    unknown_data: list[str],
) -> tuple[FitStatus, FitStatus, FactorResult]:
    cand_cities = {_normalize_city(c) for c in candidate.preferredLocations if _normalize_city(c)}
    job_cities = {_normalize_city(loc.city) for loc in job.locations if _normalize_city(loc.city)}
    job_is_remote = any(loc.remote for loc in job.locations)

    job_wm = job.workMode.strip().upper() if job.workMode and job.workMode.strip() else "UNSPECIFIED"
    if job_wm == "UNSPECIFIED" and job_is_remote:
        job_wm = "REMOTE"

    cand_wm = candidate.remotePreference.strip().upper() if candidate.remotePreference and candidate.remotePreference.strip() else "ANY"

    # Location fit
    if not cand_cities:
        loc_fit = FitStatus.UNKNOWN
        unknown_data.append("CANDIDATE_LOCATION_UNSPECIFIED")
    elif job_is_remote or job_wm == "REMOTE":
        loc_fit = FitStatus.MATCHED
    elif not job_cities:
        loc_fit = FitStatus.UNKNOWN
        unknown_data.append("JOB_LOCATION_UNSPECIFIED")
    elif cand_cities & job_cities:
        loc_fit = FitStatus.MATCHED
    else:
        loc_fit = FitStatus.MISMATCH

    # Work mode fit
    if job_wm == "UNSPECIFIED":
        wm_fit = FitStatus.UNKNOWN
        unknown_data.append("JOB_WORK_MODE_UNSPECIFIED")
    elif cand_wm == "ANY":
        wm_fit = FitStatus.MATCHED
    elif cand_wm == "REMOTE_ONLY":
        wm_fit = FitStatus.MATCHED if job_wm == "REMOTE" else FitStatus.MISMATCH
    elif cand_wm in {"HYBRID", "HYBRID_OK"}:
        wm_fit = FitStatus.MATCHED if job_wm in {"REMOTE", "HYBRID"} else FitStatus.MISMATCH
    elif cand_wm == "ONSITE_ONLY":
        wm_fit = FitStatus.MATCHED if job_wm in {"ONSITE", "HYBRID"} else FitStatus.MISMATCH
    else:
        wm_fit = FitStatus.UNKNOWN
        unknown_data.append("CANDIDATE_WORK_MODE_UNKNOWN")

    known_sub = []
    if loc_fit != FitStatus.UNKNOWN:
        known_sub.append(100.0 if loc_fit == FitStatus.MATCHED else 0.0)
    if wm_fit != FitStatus.UNKNOWN:
        known_sub.append(100.0 if wm_fit == FitStatus.MATCHED else 0.0)

    if not known_sub:
        return loc_fit, wm_fit, FactorResult(
            factor="LOCATION_WORK_MODE",
            weight=WEIGHT_LOCATION_WORK_MODE,
            status=FitStatus.UNKNOWN,
            score=None,
            note="Location and work-mode compatibility could not be determined from available data.",
        )

    score = round(sum(known_sub) / len(known_sub), 2)
    if score >= 99.0:
        status = FitStatus.MATCHED
    elif score > 0.0:
        status = FitStatus.PARTIAL
    else:
        status = FitStatus.MISMATCH

    return loc_fit, wm_fit, FactorResult(
        factor="LOCATION_WORK_MODE",
        weight=WEIGHT_LOCATION_WORK_MODE,
        status=status,
        score=score,
        note=f"Location fit: {loc_fit.value}; work-mode fit: {wm_fit.value}.",
    )


def _evaluate_graduation(
    candidate: MatchCandidateInput,
    job: MatchJobInput,
    unknown_data: list[str],
) -> tuple[FitStatus, str]:
    if job.graduationYearMin is None and job.graduationYearMax is None:
        return FitStatus.UNKNOWN, "Graduation year range not specified by job."
    if candidate.graduationYear is None:
        unknown_data.append("CANDIDATE_GRADUATION_YEAR_UNSPECIFIED")
        return FitStatus.UNKNOWN, "Candidate graduation year is not specified."

    min_g = job.graduationYearMin
    max_g = job.graduationYearMax
    if (min_g is None or candidate.graduationYear >= min_g) and (max_g is None or candidate.graduationYear <= max_g):
        return FitStatus.MATCHED, f"Graduation year {candidate.graduationYear} fits job requirement."
    return FitStatus.MISMATCH, f"Graduation year {candidate.graduationYear} is outside job range."


def _build_matched_skills_summary(comp: SkillComparison) -> str:
    parts = []
    if comp.matchedRequired:
        parts.append(f"Required matched: {', '.join(comp.matchedRequired)}")
    if comp.matchedPreferred:
        parts.append(f"Preferred matched: {', '.join(comp.matchedPreferred)}")
    return "; ".join(parts) if parts else "No structured job skills matched in the provided resume/profile."


def _build_missing_skills_summary(comp: SkillComparison, unknown_data: list[str]) -> str:
    if "JOB_SKILLS_UNSPECIFIED" in unknown_data:
        return "Job listing has no structured skills to compare."
    parts = []
    if comp.missingRequired:
        parts.append(f"Required not found on resume/profile: {', '.join(comp.missingRequired)}")
    if comp.missingPreferred:
        parts.append(f"Preferred not found on resume/profile: {', '.join(comp.missingPreferred)}")
    if not parts:
        return "No missing structured job skills detected."
    return "; ".join(parts) + ". (Absence from the resume does not prove lack of capability.)"


def _build_eligibility_notes(
    exp_fit: FitStatus,
    loc_fit: FitStatus,
    wm_fit: FitStatus,
    grad_fit: FitStatus,
    grad_note: str,
    unknown_data: list[str],
) -> str:
    lines = [
        f"Experience fit: {exp_fit.value}",
        f"Location fit: {loc_fit.value}",
        f"Work-mode fit: {wm_fit.value}",
        f"Graduation eligibility: {grad_fit.value} ({grad_note})",
    ]
    if unknown_data:
        lines.append(f"Unknown/incomplete inputs: {', '.join(sorted(set(unknown_data)))}")
    return " | ".join(lines)


def _build_summary(
    match_score: float,
    confidence: ConfidenceLevel,
    completeness: float,
    comp: SkillComparison,
    factors: list[FactorResult],
    unknown_data: list[str],
) -> str:
    known_names = [f.factor for f in factors if f.score is not None]
    parts = [
        f"Score {match_score:.2f}/100 ({confidence.value} confidence, {completeness:.0f}% data completeness)."
    ]
    if known_names:
        parts.append(f"Computed from: {', '.join(known_names)}.")
    if comp.matchedRequired or comp.matchedPreferred:
        parts.append(
            f"Matched {len(comp.matchedRequired)} required and {len(comp.matchedPreferred)} preferred skill(s)."
        )
    if comp.missingRequired:
        parts.append(
            f"{len(comp.missingRequired)} required skill(s) were not found in the provided resume/profile."
        )
    if unknown_data:
        parts.append("Some resume or job fields are missing/ambiguous, lowering certainty.")
    return " ".join(parts)
