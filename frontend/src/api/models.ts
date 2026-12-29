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
  collectionId?: string;
  displayName?: string;
  versionNumber?: number;
  changeNotes?: string | null;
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

export interface MatchFactorItem {
  factor: string;
  weight: number | null;
  status: string;
  score: number | null;
  note: string | null;
}

export interface JobMatchItem {
  id: string;
  jobId: string;
  jobTitle?: string;
  companyName?: string;
  jobStatus?: string;
  applicationUrl?: string | null;
  location?: string | null;
  workMode?: string | null;
  employmentType?: string | null;
  experienceMinYears?: number | null;
  experienceMaxYears?: number | null;
  salaryMin?: number | null;
  salaryMax?: number | null;
  salaryCurrency?: string | null;
  postedAt?: string | null;
  firstSeenAt?: string | null;
  resumeId?: string | null;
  resumeParseResultId?: string | null;
  algorithmVersion?: string | null;
  matchScore: number;
  skillMatchScore?: number | null;
  roleRelevanceScore?: number | null;
  dataCompletenessScore?: number | null;
  confidenceLevel: string;
  locationCompatible?: boolean;
  graduationEligible?: boolean;
  experienceCompatible?: boolean;
  experienceFit?: string | null;
  locationFit?: string | null;
  workModeFit?: string | null;
  graduationFit?: string | null;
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
  factors?: MatchFactorItem[];
  unknownData?: string[];
  candidateSkillSources?: string[];
  explanation?: {
    summary?: string | null;
    matchedSkillsSummary?: string | null;
    missingSkillsSummary?: string | null;
    eligibilityNotes?: string | null;
  } | null;
  generatedAt: string;
}

export interface MatchReadinessResponse {
  state:
    | 'NO_ACTIVE_JOBS'
    | 'NO_PRIMARY_RESUME'
    | 'RESUME_PARSING_FAILED'
    | 'RESUME_NOT_PARSED'
    | 'AI_SERVICE_UNAVAILABLE'
    | 'MATCHING_IN_PROGRESS'
    | 'MATCHING_NOT_STARTED'
    | 'BELOW_THRESHOLD'
    | 'READY'
    | string;
  activeJobsCount: number;
  eligibleJobsCount: number;
  hasPrimaryResume: boolean;
  primaryResumeId: string | null;
  primaryResumeFileName: string | null;
  primaryResumeParseStatus: string | null;
  evaluatedMatchesCount: number;
  qualifiedMatchesCount: number;
  belowThresholdMatchesCount: number;
  staleMatchesCount: number;
  savedMatchesCount: number;
  aiServiceConfigured: boolean;
  aiServiceHealthy: boolean;
  matchingInProgress: boolean;
  minMatchScoreThreshold: number | null;
}

export interface FindMyMatchesSummaryResponse {
  evaluated: number;
  qualified: number;
  belowThreshold: number;
  ineligible: number;
  alreadyCurrent: number;
  failed: number;
  obsoleteDiscarded: number;
  durationMs: number;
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

export type ApplicationStatus =
  | 'PENDING_APPROVAL'
  | 'APPROVED'
  | 'SKIPPED'
  | 'SUBMITTED'
  | 'UNDER_REVIEW'
  | 'SHORTLISTED'
  | 'ASSESSMENT'
  | 'INTERVIEW'
  | 'OFFER'
  | 'OFFER_ACCEPTED'
  | 'OFFER_DECLINED'
  | 'REJECTED'
  | 'WITHDRAWN';

export interface ApplicationItem {
  id: string;
  jobId: string;
  jobMatchId?: string | null;
  resumeId?: string | null;
  applicationUrl?: string | null;
  applicationSource?: string | null;
  status: ApplicationStatus;
  userApprovedAt?: string | null;
  appliedAt: string | null;
  followUpDate?: string | null;
  referenceNumber?: string | null;
  rejectionReason?: string | null;
  withdrawalReason?: string | null;
  notes?: string | null;
  snapshotJobTitle: string | null;
  snapshotCompanyName: string | null;
  snapshotLocation: string | null;
  snapshotMatchScore: number | null;
  snapshotMatchedSkills?: string | null;
  snapshotMissingSkills?: string | null;
  snapshotResumeName?: string | null;
  createdAt?: string;
  updatedAt: string;
}

export interface ApplicationEventItem {
  id: string;
  applicationId: string;
  fromStatus: ApplicationStatus | null;
  toStatus: ApplicationStatus;
  actorType: string;
  actorUserId: string | null;
  comment: string | null;
  occurredAt: string;
}

export interface RecruiterItem {
  id: string;
  applicationId: string;
  name: string;
  designation: string | null;
  company: string | null;
  email: string | null;
  phoneNumber: string | null;
  profileUrl: string | null;
  lastContactedAt: string | null;
  followUpDate: string | null;
  notes: string | null;
}

export interface OfferItem {
  id: string;
  applicationId: string;
  receivedDate: string | null;
  offeredDesignation: string | null;
  employmentType: string | null;
  workLocation: string | null;
  workMode: string | null;
  joiningDate: string | null;
  responseDeadline: string | null;
  annualCompensation: number | null;
  fixedCompensation?: number | null;
  variableComp?: number | null;
  internshipStipend?: number | null;
  currency: string | null;
  decision: string | null;
  decisionDate: string | null;
  notes: string | null;
}

export interface CreateApplicationRequest {
  jobId: string;
  resumeId?: string | null;
  jobMatchId?: string | null;
  applicationUrl?: string | null;
  applicationSource?: string | null;
  referenceNumber?: string | null;
  followUpDate?: string | null;
  notes?: string | null;
}

export interface UpdateApplicationRequest {
  resumeId?: string | null;
  referenceNumber?: string | null;
  followUpDate?: string | null;
  notes?: string | null;
  rejectionReason?: string | null;
  withdrawalReason?: string | null;
}

export interface MarkAppliedRequest {
  resumeId?: string | null;
  appliedAt?: string | null;
  referenceNumber?: string | null;
  comment?: string | null;
}

export interface StatusUpdateRequest {
  status: ApplicationStatus;
  comment?: string | null;
  correction?: boolean;
  reason?: string | null;
  resumeId?: string | null;
  appliedAt?: string | null;
  referenceNumber?: string | null;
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
  durationMinutes?: number | null;
  meetingUrl: string | null;
  location?: string | null;
  interviewerName?: string | null;
  preparationNotes?: string | null;
  feedback?: string | null;
  result?: string | null;
  completedAt?: string | null;
}

export interface CreateInterviewRoundRequest {
  roundNumber: number;
  roundType: string;
  title: string;
  mode?: string;
  scheduledAt?: string | null;
  timezone?: string;
  durationMinutes?: number | null;
  meetingUrl?: string | null;
  location?: string | null;
  interviewerName?: string | null;
  preparationNotes?: string | null;
}

export interface UpdateInterviewRoundRequest {
  status?: string;
  mode?: string;
  scheduledAt?: string | null;
  timezone?: string;
  durationMinutes?: number | null;
  meetingUrl?: string | null;
  location?: string | null;
  interviewerName?: string | null;
  preparationNotes?: string | null;
  feedback?: string | null;
  result?: string | null;
  completedAt?: string | null;
}

export interface RecruiterRequest {
  name: string;
  designation?: string | null;
  company?: string | null;
  email?: string | null;
  phoneNumber?: string | null;
  profileUrl?: string | null;
  lastContactedAt?: string | null;
  followUpDate?: string | null;
  notes?: string | null;
}

export interface OfferRequest {
  receivedDate?: string | null;
  offeredDesignation?: string | null;
  employmentType?: string | null;
  workLocation?: string | null;
  workMode?: string | null;
  joiningDate?: string | null;
  responseDeadline?: string | null;
  annualCompensation?: number | null;
  fixedCompensation?: number | null;
  variableComp?: number | null;
  internshipStipend?: number | null;
  currency?: string | null;
  decision?: 'PENDING' | 'ACCEPTED' | 'DECLINED' | null;
  decisionDate?: string | null;
  notes?: string | null;
}

export interface NotificationPayload {
  companyName: string | null;
  jobTitle: string | null;
  location: string | null;
  workMode: string | null;
  experienceRequirement: string | null;
  matchScore: number | null;
  confidenceLevel: string | null;
  matchedSkills: string[] | null;
  missingRequiredSkills: string[] | null;
  missingPreferredSkills: string[] | null;
  applicationUrl: string | null;
  jobPublishedAt: string | null;
}

export interface NotificationItem {
  id: string;
  jobMatchId?: string | null;
  jobId?: string | null;
  notificationType?: 'JOB_MATCH_ALERT' | 'APPLICATION_UPDATE' | 'SYSTEM_ALERT' | string;
  title: string;
  body: string;
  read: boolean;
  readAt?: string | null;
  createdAt: string;
  payload?: NotificationPayload | null;
}

export interface NotificationSummaryResponse {
  unreadCount: number;
  totalVisible: number;
  exceptionalCount: number;
  strongCount: number;
  goodCount: number;
  careerUpdatesCount: number;
  accountSecurityCount: number;
  inAppEnabled: boolean;
  emailEnabled: boolean;
  serverGmailJobAlertsEnabled: boolean;
  serverGmailDryRun: boolean;
  autoMatchingEnabled?: boolean;
  orchestrationEnabled?: boolean;
  qualifiedMatchesWithoutNotification?: number;
  digestHourLocal?: number;
  maxOpeningsPerDigest?: number;
  maxImmediatePerDay?: number;
  topSpotlight: NotificationItem | null;
}

export interface NotificationReconciliationResult {
  dryRun: boolean;
  inspected: number;
  eligibleMissing: number;
  created: number;
  alreadyNotified: number;
  ineligible: number;
  duplicatesPrevented: number;
}

export interface NotificationPreferenceDto {
  timezone: string;
  emailEnabled: boolean;
  whatsappEnabled: boolean;
  inAppEnabled: boolean;
  immediateEnabled: boolean;
  minMatchScore: number;
  quietHoursStart: string | null;
  quietHoursEnd: string | null;
  deliveryMode?: 'INSTANT' | 'DAILY_DIGEST' | 'CUSTOM_SCHEDULE' | 'HYBRID' | 'EMAIL_DISABLED' | string;
  selectedDays?: string[];
  deliveryTimes?: string[];
  digestSize?: number;
  instantMinMatchScore?: number;
  maxImmediatePerDay?: number;
  maxDigestsPerDay?: number;
  paused?: boolean;
  nextExecutionAt?: string | null;
  nextExecutionLabel?: string | null;
  lastSuccessfulDeliveryAt?: string | null;
  lastAttemptAt?: string | null;
  scheduleVersion?: number;
}

// ---------------------------------------------------------------------------
// Career Analytics (Task 1.17.9)
// ---------------------------------------------------------------------------

export interface AnalyticsFilterMeta {
  range: string;
  fromDate: string | null;
  toDate: string;
  timezone: string;
  previousFromDate: string | null;
  previousToDate: string | null;
  comparisonAvailable: boolean;
  company: string | null;
  role: string | null;
  location: string | null;
  employmentType: string | null;
  workMode: string | null;
  resumeId: string | null;
}

export interface AnalyticsTrendPoint {
  label: string;
  date: string;
  value: number;
}

export interface AnalyticsKpiMetric {
  key: string;
  label: string;
  currentValue: number | null;
  previousValue: number | null;
  absoluteDelta: number | null;
  changeValue: number | null;
  changeUnit: 'COUNT' | 'PERCENT' | 'PERCENTAGE_POINTS' | 'SCORE';
  numerator: number | null;
  denominator: number | null;
  comparisonAvailable: boolean;
  comparisonNote: string | null;
  populationBasis: string;
  explanation: string;
  trend: AnalyticsTrendPoint[];
}

export interface AnalyticsMilestoneCount {
  milestone: string;
  label: string;
  count: number;
  denominator: number;
  rate: number;
  evidenceNote: string;
}

export interface AnalyticsFilterOptions {
  companies: string[];
  roles: string[];
  locations: string[];
  employmentTypes: string[];
  workModes: string[];
  resumes: {
    id: string;
    displayName: string;
    versionNumber: number | null;
    primary: boolean;
    deleted: boolean;
  }[];
}

export interface AnalyticsInsightItem {
  id: string;
  category: string;
  severity: 'ACTION' | 'POSITIVE' | 'WARNING' | 'INFO';
  title: string;
  observation: string;
  evidence: string;
  timePeriod: string;
  sampleSize: number | null;
  suggestedAction: string;
  targetRoute: string;
}

export interface AnalyticsOverviewResponse {
  filters: AnalyticsFilterMeta;
  totalSavedJobs: number;
  totalApplicationsAllTime: number;
  totalSubmittedInPeriod: number;
  totalSubmittedAllTime: number;
  upcomingFollowUps: number;
  overdueFollowUps: number;
  upcomingInterviews: number;
  assessmentsPending: number;
  offersAccepted: number;
  offersDeclined: number;
  undecidedOffers: number;
  offerAcceptanceRate: number;
  kpis: AnalyticsKpiMetric[];
  milestones: AnalyticsMilestoneCount[];
  topInsights: AnalyticsInsightItem[];
  availableFilters: AnalyticsFilterOptions;
}

export interface AnalyticsTimelineBucket {
  label: string;
  startDate: string;
  endDate: string;
  currentCount: number;
  previousCount: number;
}

export interface AnalyticsStatusCount {
  status: string;
  label: string;
  count: number;
}

export interface AnalyticsOutcomeSummary {
  rejected: number;
  withdrawn: number;
  offerAccepted: number;
  offerDeclined: number;
  pendingActive: number;
  totalSubmitted: number;
}

export interface AnalyticsCalendarDay {
  date: string;
  count: number;
  weekday: number;
}

export interface AnalyticsApplicationsResponse {
  filters: AnalyticsFilterMeta;
  granularity: 'DAILY' | 'WEEKLY' | 'MONTHLY';
  totalSubmittedInPeriod: number;
  totalSubmittedPreviousPeriod: number;
  timeline: AnalyticsTimelineBucket[];
  milestones: AnalyticsMilestoneCount[];
  statusDistribution: AnalyticsStatusCount[];
  outcomes: AnalyticsOutcomeSummary;
  activityCalendar: AnalyticsCalendarDay[];
  methodologyNote: string;
}

export interface AnalyticsRoundTypeBreakdown {
  roundType: string;
  label: string;
  total: number;
  scheduled: number;
  completed: number;
  passed: number;
  failed: number;
  resultPending: number;
  cancelled: number;
  rescheduled: number;
  pastAwaitingUpdate: number;
}

export interface AnalyticsFeedbackSummary {
  roundId: string;
  applicationId: string;
  companyName: string;
  jobTitle: string;
  roundType: string;
  status: string;
  result: string | null;
  completedAt: string | null;
  feedback: string;
}

export interface AnalyticsInterviewsResponse {
  filters: AnalyticsFilterMeta;
  totalRounds: number;
  scheduledRounds: number;
  completedRounds: number;
  cancelledRounds: number;
  rescheduledRounds: number;
  upcomingInterviews: number;
  assessmentsPending: number;
  assessmentsCompleted: number;
  pastAwaitingUpdate: number;
  medianDaysToFirstInterview: number | null;
  submissionToInterviewSamples: number;
  medianDaysInterviewToOffer: number | null;
  interviewToOfferSamples: number;
  byRoundType: AnalyticsRoundTypeBreakdown[];
  recentFeedback: AnalyticsFeedbackSummary[];
  methodologyNote: string;
}

export interface AnalyticsResumePerformanceItem {
  key: string;
  resumeId: string | null;
  collectionId: string | null;
  displayName: string;
  versionNumber: number | null;
  primary: boolean;
  deleted: boolean;
  unattributed: boolean;
  applicationsSubmitted: number;
  shortlists: number;
  interviewsReached: number;
  offersReceived: number;
  interviewRate: number;
  offerRate: number;
  averageMatchScore: number | null;
  scoreSampleCount: number;
  lowSampleWarning: boolean;
  sampleWarningMessage: string | null;
}

export interface AnalyticsResumesResponse {
  filters: AnalyticsFilterMeta;
  totalVersions: number;
  totalSubmittedInPeriod: number;
  unattributedApplications: number;
  versions: AnalyticsResumePerformanceItem[];
  methodologyNote: string;
}

export interface AnalyticsSkillDemandItem {
  skillKey: string;
  skillName: string;
  requiredByJobs: number;
  preferredByJobs: number;
  totalDistinctJobs: number;
  matchedInJobs: number;
  missingRequiredInJobs: number;
  missingPreferredInJobs: number;
  coverageRate: number;
  companyCount: number;
  companies: string[];
  roles: string[];
  jobIds: string[];
}

export interface AnalyticsSkillPriorityItem {
  skillKey: string;
  skillName: string;
  priorityScore: number;
  requiredByJobs: number;
  preferredByJobs: number;
  missingEvidenceJobs: number;
  companyCount: number;
  rationale: string;
  companies: string[];
  jobIds: string[];
}

export interface AnalyticsSkillsResponse {
  filters: AnalyticsFilterMeta;
  dataProvenance: string;
  analyzedJobsCount: number;
  jobsWithSkillRequirements: number;
  overallRequiredSkillCoverage: number;
  totalRequiredMentions: number;
  matchedRequiredMentions: number;
  hasResumeEvidence: boolean;
  mostRequestedSkills: AnalyticsSkillDemandItem[];
  mostMatchedSkills: AnalyticsSkillDemandItem[];
  missingRequiredSkills: AnalyticsSkillDemandItem[];
  missingPreferredSkills: AnalyticsSkillDemandItem[];
  resumeSupportedSkills: AnalyticsSkillDemandItem[];
  improvementPriorities: AnalyticsSkillPriorityItem[];
  methodologyNote: string;
}

export interface AnalyticsCompanyApplicationItem {
  applicationId: string;
  jobId: string;
  jobTitle: string;
  status: string;
  appliedAt: string | null;
  updatedAt: string | null;
  snapshotMatchScore: number | null;
  snapshotResumeName: string | null;
}

export interface AnalyticsCompanyPerformanceItem {
  companyName: string;
  applicationsCount: number;
  submittedCount: number;
  shortlistsCount: number;
  interviewsCount: number;
  offersCount: number;
  currentStatuses: Record<string, number>;
  lastInteractionAt: string | null;
  averageMatchScore: number | null;
  scoreSampleCount: number;
  applications: AnalyticsCompanyApplicationItem[];
}

export interface AnalyticsCompaniesResponse {
  filters: AnalyticsFilterMeta;
  totalCompanies: number;
  page: number;
  size: number;
  totalPages: number;
  companies: AnalyticsCompanyPerformanceItem[];
  methodologyNote: string;
}

export interface AnalyticsInsightsResponse {
  filters: AnalyticsFilterMeta;
  insights: AnalyticsInsightItem[];
  methodologyNote: string;
}

export interface JobMatchAnalysisResponse {
  sideEffectFree: boolean;
  jobId: string;
  jobTitle: string;
  companyName: string;
  jobStatus: string;
  location: string | null;
  workMode: string | null;
  employmentType: string | null;
  resumeId: string | null;
  resumeDisplayName: string | null;
  resumeVersionNumber: number | null;
  resumePrimary: boolean;
  resumeParseStatus: string | null;
  resumeParseResultId: string | null;
  algorithmVersion: string;
  matchScore: number;
  skillMatchScore: number;
  roleRelevanceScore: number;
  dataCompletenessScore: number;
  confidenceLevel: string;
  experienceFit: string;
  locationFit: string;
  workModeFit: string;
  graduationFit: string;
  skills: {
    matchedRequired: string[];
    missingRequired: string[];
    matchedPreferred: string[];
    missingPreferred: string[];
  };
  factors: { factor: string; weight: number | null; status: string; score: number | null; note: string }[];
  unknownData: string[];
  candidateSkillSources: string[];
  explanation: {
    summary: string;
    matchedSkillsSummary: string | null;
    missingSkillsSummary: string | null;
    eligibilityNotes: string | null;
  };
  analyzedAt: string;
}

// ---------------------------------------------------------------------------
// Company Intelligence (Task 1.17.10)
// ---------------------------------------------------------------------------

export interface CompanyDirectoryItem {
  id: string;
  slug: string;
  name: string;
  industry: string | null;
  headquartersLocation: string | null;
  countryCode: string | null;
  companySizeCategory: string | null;
  verificationStatus: string;
  careersVerificationStatus: string;
  officialWebsite: string | null;
  careersUrl: string | null;
  activeOpenings: number;
  qualifiedMatches: number;
  analyzedJobsCount: number;
  bestMatchScore: number | null;
  previouslyApplied: boolean;
  savedJobsCount: number;
  roleTags: string[];
  recommendationReasons: string[];
  latestPostedAt: string | null;
}

export interface CompanyDirectoryResponse {
  summary: {
    totalVerifiedCompanies: number;
    companiesWithOpenings: number;
    companiesWithQualifiedMatches: number;
    companiesPreviouslyApplied: number;
  };
  content: CompanyDirectoryItem[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
  empty: boolean;
}

export interface CompanyDetailResponse {
  id: string;
  slug: string;
  name: string;
  industry: string | null;
  description: string | null;
  headquartersLocation: string | null;
  countryCode: string | null;
  companySizeCategory: string | null;
  verificationStatus: string;
  lastVerifiedAt: string | null;
  officialWebsite: string | null;
  careersUrl: string | null;
  careersVerificationStatus: string;
  activeOpenings: number;
  analyzedJobsCount: number;
  qualifiedMatches: number;
  belowThresholdMatches: number;
  bestMatchScore: number | null;
  averageMatchScore: number | null;
  savedJobsCount: number;
  submittedApplicationsCount: number;
  previouslyApplied: boolean;
  roleTags: string[];
  activeLocations: string[];
  recommendationReasons: string[];
}

export interface CompanySkillItem {
  skillKey: string;
  skillName: string;
  requiredInJobs: number;
  preferredInJobs: number;
  matchedInJobs: number;
  missingRequiredInJobs: number;
  jobIds: string[];
}

export interface CompanyInsightsResponse {
  companyId: string;
  companyName: string;
  activeOpenings: number;
  analyzedJobsCount: number;
  qualifiedMatches: number;
  belowThresholdMatches: number;
  bestMatchScore: number | null;
  averageMatchScore: number | null;
  requiredSkills: CompanySkillItem[];
  preferredSkills: CompanySkillItem[];
  missingRequiredSkills: CompanySkillItem[];
  methodologyNote: string;
}

export interface CompanyHistoryResponse {
  companyId: string;
  companyName: string;
  totalSubmitted: number;
  savedJobsCount: number;
  activeApplications: number;
  interviewMilestones: number;
  offersReceived: number;
  rejections: number;
  withdrawals: number;
  lastActivityAt: string | null;
  applications: {
    applicationId: string;
    jobId: string;
    jobTitle: string;
    status: string;
    appliedAt: string | null;
    updatedAt: string | null;
    snapshotMatchScore: number | null;
    snapshotResumeName: string | null;
    followUpDate: string | null;
  }[];
  methodologyNote: string;
}

export interface CompanyFilterOptionsResponse {
  industries: string[];
  sizeCategories: string[];
  headquartersLocations: string[];
  employmentTypes: string[];
  workModes: string[];
}
