from enum import Enum
from typing import Optional

from pydantic import BaseModel, Field


class FitStatus(str, Enum):
    MATCHED = "MATCHED"
    PARTIAL = "PARTIAL"
    MISMATCH = "MISMATCH"
    UNKNOWN = "UNKNOWN"


class ConfidenceLevel(str, Enum):
    HIGH = "HIGH"
    MEDIUM = "MEDIUM"
    LOW = "LOW"


class MatchCandidateInput(BaseModel):
    skills: list[str] = Field(default_factory=list)
    totalExperienceMonths: Optional[int] = Field(default=None, ge=0)
    experienceDurationStatus: str = "UNKNOWN"
    resumeConfidence: str = "UNKNOWN"
    graduationYear: Optional[int] = Field(default=None, ge=1950, le=2100)
    preferredRoles: list[str] = Field(default_factory=list)
    preferredLocations: list[str] = Field(default_factory=list)
    remotePreference: Optional[str] = None
    hasParsedResume: bool = False


class MatchLocationInput(BaseModel):
    city: Optional[str] = None
    state: Optional[str] = None
    countryCode: Optional[str] = None
    remote: bool = False


class MatchJobInput(BaseModel):
    title: str = ""
    roleCategory: Optional[str] = None
    requiredSkills: list[str] = Field(default_factory=list)
    preferredSkills: list[str] = Field(default_factory=list)
    experienceMinYears: Optional[float] = Field(default=None, ge=0)
    experienceMaxYears: Optional[float] = Field(default=None, ge=0)
    graduationYearMin: Optional[int] = Field(default=None, ge=1950, le=2100)
    graduationYearMax: Optional[int] = Field(default=None, ge=1950, le=2100)
    workMode: Optional[str] = None
    locations: list[MatchLocationInput] = Field(default_factory=list)


class MatchScoreRequest(BaseModel):
    candidate: MatchCandidateInput
    job: MatchJobInput


class SkillComparison(BaseModel):
    matchedRequired: list[str] = Field(default_factory=list)
    missingRequired: list[str] = Field(default_factory=list)
    matchedPreferred: list[str] = Field(default_factory=list)
    missingPreferred: list[str] = Field(default_factory=list)


class FactorResult(BaseModel):
    factor: str
    weight: float
    status: FitStatus
    score: Optional[float] = Field(default=None, ge=0, le=100)
    note: str


class MatchScoreResponse(BaseModel):
    algorithmVersion: str
    matchScore: float = Field(ge=0, le=100)
    skillMatchScore: float = Field(ge=0, le=100)
    roleRelevanceScore: float = Field(ge=0, le=100)
    dataCompletenessScore: float = Field(ge=0, le=100)
    confidenceLevel: ConfidenceLevel
    experienceFit: FitStatus
    locationFit: FitStatus
    workModeFit: FitStatus
    graduationFit: FitStatus
    skills: SkillComparison
    factors: list[FactorResult]
    unknownData: list[str] = Field(default_factory=list)
    summary: str
    matchedSkillsSummary: str
    missingSkillsSummary: str
    eligibilityNotes: str
