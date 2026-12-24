from enum import Enum
from typing import Optional
from pydantic import BaseModel, Field


class ConfidenceLevel(str, Enum):
    HIGH = "HIGH"
    MEDIUM = "MEDIUM"
    LOW = "LOW"


class SkillStatus(str, Enum):
    CONFIRMED = "CONFIRMED"
    AMBIGUOUS = "AMBIGUOUS"


class ExperienceDurationStatus(str, Enum):
    COMPUTED = "COMPUTED"
    PARTIAL = "PARTIAL"
    UNKNOWN = "UNKNOWN"


class DetectedFormat(str, Enum):
    PDF = "PDF"
    DOCX = "DOCX"
    DOC = "DOC"
    UNKNOWN = "UNKNOWN"


class ParsedSkill(BaseModel):
    name: str
    normalizedName: str
    confidence: ConfidenceLevel
    status: SkillStatus


class ParsedEducation(BaseModel):
    institution: Optional[str] = None
    degree: Optional[str] = None
    fieldOfStudy: Optional[str] = None
    startDate: Optional[str] = None
    endDate: Optional[str] = None
    isCurrent: Optional[bool] = None
    gradeText: Optional[str] = None
    confidence: ConfidenceLevel
    missingFields: list[str] = Field(default_factory=list)


class ParsedExperience(BaseModel):
    company: Optional[str] = None
    title: Optional[str] = None
    employmentType: Optional[str] = None
    location: Optional[str] = None
    startDate: Optional[str] = None
    endDate: Optional[str] = None
    isCurrent: Optional[bool] = None
    durationMonths: Optional[int] = None
    descriptionSummary: Optional[str] = None
    confidence: ConfidenceLevel
    missingFields: list[str] = Field(default_factory=list)


class ParsedProject(BaseModel):
    title: Optional[str] = None
    summary: Optional[str] = None
    techStack: list[str] = Field(default_factory=list)
    startDate: Optional[str] = None
    endDate: Optional[str] = None
    confidence: ConfidenceLevel
    missingFields: list[str] = Field(default_factory=list)


class ParsedResumeData(BaseModel):
    skills: list[ParsedSkill] = Field(default_factory=list)
    educations: list[ParsedEducation] = Field(default_factory=list)
    experiences: list[ParsedExperience] = Field(default_factory=list)
    totalExperienceMonths: Optional[int] = None
    experienceDurationStatus: ExperienceDurationStatus = ExperienceDurationStatus.UNKNOWN
    projects: list[ParsedProject] = Field(default_factory=list)


class ParsedResumeResponse(BaseModel):
    parserVersion: str
    detectedFormat: DetectedFormat
    overallConfidence: ConfidenceLevel
    warnings: list[str] = Field(default_factory=list)
    parsedData: ParsedResumeData


class ParseErrorResponse(BaseModel):
    errorCode: str
    message: str
    detectedFormat: DetectedFormat = DetectedFormat.UNKNOWN
