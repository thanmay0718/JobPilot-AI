/**
 * Typed API contracts matching the Spring Boot backend DTOs.
 */

export interface UserResponse {
  id: string;
  email: string;
  fullName: string;
  accountStatus: string;
  emailVerified: boolean;
  roles: string[];
  lastLoginAt: string | null;
  createdAt: string;
}

export interface AuthResponse {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  expiresInMs: number;
  user: UserResponse;
}

export interface RegisterRequest {
  firstName: string;
  lastName: string;
  email: string;
  password: string;
}

export interface LoginRequest {
  email: string;
  password: string;
}

export interface OnboardingStatusResponse {
  onboardingCompleted: boolean;
  onboardingCompletedAt: string | null;
  profileCompletionPercentage: number;
  completedSections: string[];
  pendingSections: string[];
  missingRequiredFields: string[];
}

export type ExperienceLevel = 'INTERN' | 'FRESHER' | 'JUNIOR' | 'MID_LEVEL' | 'SENIOR';
export type AcademicScoreScale = 'CGPA_10' | 'CGPA_4' | 'PERCENTAGE';

export interface ProfileUpdateRequest {
  fullName?: string | null;
  phoneNumber?: string | null;
  collegeName?: string | null;
  degree?: string | null;
  branch?: string | null;
  graduationYear?: number | null;
  academicScore?: number | null;
  academicScoreType?: AcademicScoreScale | null;
  experienceLevel?: ExperienceLevel | null;
  totalExperienceYears?: number | null;
  githubUrl?: string | null;
  linkedinUrl?: string | null;
  portfolioUrl?: string | null;
  currentCity?: string | null;
  currentState?: string | null;
  currentCountry?: string | null;
}

export interface UserProfileResponse {
  id?: string;
  fullName?: string | null;
  phoneNumber?: string | null;
  collegeName?: string | null;
  degree?: string | null;
  branch?: string | null;
  graduationYear?: number | null;
  academicScore?: number | null;
  academicScoreType?: AcademicScoreScale | null;
  experienceLevel?: ExperienceLevel | null;
  totalExperienceYears?: number | null;
  githubUrl?: string | null;
  linkedinUrl?: string | null;
  portfolioUrl?: string | null;
  currentCity?: string | null;
  currentState?: string | null;
  currentCountry?: string | null;
}

export interface EducationRequest {
  institutionName: string;
  degree: string;
  fieldOfStudy?: string | null;
  startDate?: string | null;
  endDate?: string | null;
  current: boolean;
  gradeValue?: number | null;
  gradeScale?: AcademicScoreScale | null;
  description?: string | null;
}

export interface EducationResponse extends EducationRequest {
  id: string;
}

export type SkillCategory = 'TECHNICAL' | 'NON_TECHNICAL' | 'TOOL' | 'DOMAIN';
export type SkillProficiencyLevel = 'BEGINNER' | 'INTERMEDIATE' | 'ADVANCED' | 'EXPERT';

export interface UserSkillRequest {
  skillName: string;
  category: SkillCategory;
  proficiencyLevel: SkillProficiencyLevel;
  yearsOfExperience?: number | null;
  primary: boolean;
}

export interface UserSkillResponse extends UserSkillRequest {
  id: string;
  skillId?: string;
}

export type RoleCategory =
  | 'SDE_SOFTWARE_ENGINEER'
  | 'JAVA_BACKEND_DEVELOPER'
  | 'FULL_STACK_DEVELOPER'
  | 'SOFTWARE_ENGINEERING_INTERN'
  | 'GRADUATE_ENGINEER_TRAINEE';

export type RemotePreference = 'ONSITE_ONLY' | 'HYBRID' | 'REMOTE_ONLY' | 'ANY';

export interface PreferredRoleDto {
  roleCategory?: RoleCategory | null;
  customRoleLabel?: string | null;
  priorityRank: number;
}

export interface PreferredLocationDto {
  city: string;
  state?: string | null;
  countryCode: string;
  remoteRegion: boolean;
}

export interface JobPreferencesRequest {
  remotePreference: RemotePreference;
  minExpectedSalary?: number | null;
  maxExpectedSalary?: number | null;
  salaryCurrency?: string | null;
  minMatchScore?: number | null;
  noticePeriodDays?: number | null;
  preferredRoles: PreferredRoleDto[];
  preferredLocations: PreferredLocationDto[];
}

export interface JobPreferencesResponse extends JobPreferencesRequest {
  id?: string;
}

export type ResumeParseStatus = 'PENDING' | 'PARSING' | 'PARSED' | 'FAILED' | string;

export interface ResumeResponse {
  id: string;
  fileName: string;
  contentType: string;
  fileSizeBytes: number;
  primary: boolean;
  parseStatus: ResumeParseStatus;
  uploadedAt: string;
  parsedAt: string | null;
}

export interface ParsedSkillDto {
  name: string;
  normalizedName: string;
  confidence: string;
  status: string;
}

export interface ParsedEducationDto {
  institution: string | null;
  degree: string | null;
  fieldOfStudy: string | null;
  startDate: string | null;
  endDate: string | null;
  isCurrent: boolean | null;
  gradeText: string | null;
  confidence: string;
  missingFields: string[];
}

export interface ParsedExperienceDto {
  company: string | null;
  title: string | null;
  employmentType: string | null;
  location: string | null;
  startDate: string | null;
  endDate: string | null;
  isCurrent: boolean | null;
  durationMonths: number | null;
  descriptionSummary: string | null;
  confidence: string;
  missingFields: string[];
}

export interface ParsedProjectDto {
  title: string | null;
  summary: string | null;
  techStack: string[];
  startDate: string | null;
  endDate: string | null;
  confidence: string;
  missingFields: string[];
}

export interface ResumeParseResponse {
  resumeId: string;
  parseStatus: ResumeParseStatus;
  parsedAt: string | null;
  parserVersion: string | null;
  detectedFormat: string | null;
  overallConfidence: string | null;
  warnings: string[];
  errorCode: string | null;
  errorSummary: string | null;
  parsedData: {
    skills: ParsedSkillDto[];
    educations: ParsedEducationDto[];
    experiences: ParsedExperienceDto[];
    totalExperienceMonths: number | null;
    experienceDurationStatus: string | null;
    projects: ParsedProjectDto[];
  } | null;
}

export interface FullProfileResponse {
  profile: UserProfileResponse | null;
  educations?: EducationResponse[];
  skills?: UserSkillResponse[];
  resumes?: ResumeResponse[];
  preferences?: JobPreferencesResponse | null;
  onboardingStatus?: OnboardingStatusResponse | null;
}

export interface ApplicationStatisticsResponse {
  totalSavedJobs: number;
  totalSubmitted: number;
  underReview: number;
  shortlisted: number;
  assessmentsPending: number;
  interviewsScheduled: number;
  interviewsCompleted: number;
  offersReceived: number;
  offersAccepted: number;
  offersDeclined: number;
  rejections: number;
  withdrawals: number;
  upcomingInterviews: number;
  upcomingFollowUps: number;
  submittedToday: number;
  submittedThisWeek: number;
  submittedThisMonth: number;
  averageMatchScore: number | null;
  applicationToShortlistRate: number;
  applicationToInterviewRate: number;
  applicationToOfferRate: number;
  offerAcceptanceRate: number;
}

export interface DashboardSummaryResponse {
  eligibleOpportunities: number;
  qualifiedMatches: number;
  unreadNotifications: number;
  applicationStats: ApplicationStatisticsResponse;
  onboardingStatus: OnboardingStatusResponse;
}

export interface JobMatchItem {
  id: string;
  jobId: string;
  jobTitle?: string;
  companyName?: string;
  jobStatus?: string;
  applicationUrl?: string;
  location?: string | null;
  workMode?: string | null;
  workModeFit?: string | null;
  employmentType?: string | null;
  matchScore: number;
  confidenceLevel: string;
  qualificationStatus: string;
  qualificationReason?: string | null;
  stale: boolean;
  latest: boolean;
  skills?: {
    matchedRequired?: string[];
    missingRequired?: string[];
    matchedPreferred?: string[];
    missingPreferred?: string[];
  };
  explanation?: {
    summary?: string | null;
    matchedSkillsSummary?: string | null;
    missingSkillsSummary?: string | null;
    eligibilityNotes?: string | null;
  } | null;
  generatedAt: string;
}

export interface EmailVerificationRequestResult {
  status: string;
  maskedEmail: string;
  liveDeliveryEnabled: boolean;
  expiresAt: string | null;
  message: string;
}

export interface JobLocationItem {
  city: string | null;
  state: string | null;
  countryCode: string | null;
  remote: boolean;
  rawLocationText: string | null;
}

export interface PublicJobSummaryItem {
  id: string;
  companyId: string;
  companyName: string;
  title: string;
  canonicalUrl: string;
  roleCategory: RoleCategory | null;
  workMode: string | null;
  employmentType: string | null;
  experienceMinYears: number | null;
  experienceMaxYears: number | null;
  salaryMin: number | null;
  salaryMax: number | null;
  salaryCurrency: string | null;
  postedAt: string | null;
  firstSeenAt: string | null;
  locations: JobLocationItem[];
}

export interface PublicJobDetailItem extends PublicJobSummaryItem {
  description: string | null;
  requiredQualifications: string | null;
  applicationDeadline: string | null;
  status: string;
}

export interface EligibleJobItem {
  job: PublicJobSummaryItem;
  eligibilityStatus: 'CONFIRMED' | 'PARTIAL_UNKNOWN' | string;
  notes?: string[];
}

export interface SavedJobItem {
  id: string;
  jobId: string;
  jobTitle: string;
  companyName: string;
  jobStatus: string;
  applicationUrl: string;
  notes: string | null;
  alreadyApplied: boolean;
  savedAt: string;
}

export interface ApplicationItem {
  id: string;
  jobId: string;
  status: string;
  appliedAt: string | null;
  snapshotJobTitle: string | null;
  snapshotCompanyName: string | null;
  snapshotLocation: string | null;
  snapshotMatchScore: number | null;
  updatedAt: string;
}

export interface InterviewRoundItem {
  id: string;
  applicationId: string;
  jobTitle: string | null;
  companyName: string | null;
  roundNumber: number;
  roundType: string;
  title: string;
  status: string;
  mode: string;
  scheduledAt: string | null;
  timezone: string;
  meetingUrl: string | null;
}

export interface NotificationItem {
  id: string;
  title: string;
  body: string;
  read: boolean;
  createdAt: string;
}
