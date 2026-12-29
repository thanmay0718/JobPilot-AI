import { apiRequest, apiRequestBlob, type PageResponse } from './client';
import type {
  ApplicationEventItem,
  ApplicationItem,
  ApplicationStatisticsResponse,
  ApplicationStatus,
  AuthResponse,
  CreateApplicationRequest,
  CreateInterviewRoundRequest,
  DashboardSummaryResponse,
  EducationRequest,
  EducationResponse,
  EmailVerificationRequestResult,
  EligibleJobItem,
  FindMyMatchesSummaryResponse,
  FullProfileResponse,
  InterviewRoundItem,
  JobMatchItem,
  JobPreferencesRequest,
  JobPreferencesResponse,
  LoginRequest,
  MarkAppliedRequest,
  MatchReadinessResponse,
  NotificationItem,
  OfferItem,
  OfferRequest,
  OnboardingStatusResponse,
  ProfileUpdateRequest,
  PublicJobDetailItem,
  PublicJobSummaryItem,
  RecruiterItem,
  RecruiterRequest,
  RegisterRequest,
  ResumeParseResponse,
  ResumeResponse,
  SavedJobItem,
  StatusUpdateRequest,
  UpdateApplicationRequest,
  UpdateInterviewRoundRequest,
  UserResponse,
  UserSkillRequest,
  UserSkillResponse,
} from './models';

export const authApi = {
  register: (body: RegisterRequest) =>
    apiRequest<AuthResponse>('/api/v1/auth/register', { method: 'POST', body, auth: false }),
  login: (body: LoginRequest) =>
    apiRequest<AuthResponse>('/api/v1/auth/login', { method: 'POST', body, auth: false }),
  logout: (refreshToken: string) =>
    apiRequest<void>('/api/v1/auth/logout', { method: 'POST', body: { refreshToken }, auth: false, _retried: true }),
  me: () => apiRequest<UserResponse>('/api/v1/auth/me'),
  requestEmailVerification: () =>
    apiRequest<EmailVerificationRequestResult>('/api/v1/auth/email-verification/request', { method: 'POST' }),
  confirmEmailVerification: (token: string) =>
    apiRequest<{ verified: boolean; alreadyVerified: boolean; message: string }>(
      '/api/v1/auth/email-verification/confirm',
      { method: 'POST', body: { token }, auth: false }
    ),
};

export const onboardingApi = {
  status: () => apiRequest<OnboardingStatusResponse>('/api/v1/onboarding/status'),
  complete: () => apiRequest<OnboardingStatusResponse>('/api/v1/onboarding/complete', { method: 'PUT' }),
};

export const profileApi = {
  get: () => apiRequest<FullProfileResponse>('/api/v1/profile'),
  update: (body: ProfileUpdateRequest) => apiRequest<FullProfileResponse>('/api/v1/profile', { method: 'PUT', body }),
};

export const educationApi = {
  list: () => apiRequest<EducationResponse[]>('/api/v1/profile/education'),
  create: (body: EducationRequest) => apiRequest<EducationResponse>('/api/v1/profile/education', { method: 'POST', body }),
  update: (id: string, body: EducationRequest) =>
    apiRequest<EducationResponse>(`/api/v1/profile/education/${id}`, { method: 'PUT', body }),
  remove: (id: string) => apiRequest<void>(`/api/v1/profile/education/${id}`, { method: 'DELETE' }),
};

export const skillsApi = {
  list: () => apiRequest<UserSkillResponse[]>('/api/v1/profile/skills'),
  add: (body: UserSkillRequest) => apiRequest<UserSkillResponse>('/api/v1/profile/skills', { method: 'POST', body }),
  remove: (id: string) => apiRequest<void>(`/api/v1/profile/skills/${id}`, { method: 'DELETE' }),
};

export const preferencesApi = {
  get: () => apiRequest<JobPreferencesResponse>('/api/v1/profile/preferences'),
  update: (body: JobPreferencesRequest) =>
    apiRequest<JobPreferencesResponse>('/api/v1/profile/preferences', { method: 'PUT', body }),
};

export const resumeApi = {
  list: () => apiRequest<ResumeResponse[]>('/api/v1/profile/resume'),
  upload: (file: File, primary = true) => {
    const formData = new FormData();
    formData.append('file', file);
    return apiRequest<ResumeResponse>(`/api/v1/profile/resume?primary=${primary ? 'true' : 'false'}`, {
      method: 'POST',
      formData,
      timeoutMs: 60000,
    });
  },
  parse: (id: string) =>
    apiRequest<ResumeParseResponse>(`/api/v1/profile/resume/${id}/parse`, {
      method: 'POST',
      timeoutMs: 60000,
    }),
  getParsed: (id: string) => apiRequest<ResumeParseResponse>(`/api/v1/profile/resume/${id}/parsed`),
  setPrimary: (id: string) => apiRequest<ResumeResponse>(`/api/v1/profile/resume/${id}/primary`, { method: 'PUT' }),
  rename: (id: string, displayName: string) =>
    apiRequest<ResumeResponse>(`/api/v1/profile/resume/${id}/rename`, { method: 'PATCH', body: { displayName } }),
  uploadVersion: (collectionId: string, file: File, changeNotes?: string) => {
    const formData = new FormData();
    formData.append('file', file);
    const qs = changeNotes?.trim() ? `?changeNotes=${encodeURIComponent(changeNotes.trim())}` : '';
    return apiRequest<ResumeResponse>(`/api/v1/profile/resume/${collectionId}/versions${qs}`, {
      method: 'POST',
      formData,
      timeoutMs: 60000,
    });
  },
  listVersions: (id: string) => apiRequest<ResumeResponse[]>(`/api/v1/profile/resume/${id}/versions`),
  downloadBlob: (id: string) => apiRequestBlob(`/api/v1/profile/resume/${id}/download`),
  remove: (id: string) => apiRequest<void>(`/api/v1/profile/resume/${id}`, { method: 'DELETE' }),
};

export const dashboardApi = {
  summary: () => apiRequest<DashboardSummaryResponse>('/api/v1/dashboard/summary'),
};

export interface MatchSearchParams {
  q?: string;
  location?: string;
  workMode?: string;
  employmentType?: string;
  confidenceLevel?: string;
  minScore?: number | null;
  qualifiedOnly?: boolean;
  belowThresholdOnly?: boolean;
  savedOnly?: boolean;
  postedAfter?: string;
  sortBy?: 'score_desc' | 'posted_desc' | 'matched_desc' | 'company_asc';
  page?: number;
  size?: number;
}

export const matchesApi = {
  readiness: () => apiRequest<MatchReadinessResponse>('/api/v1/matches/readiness'),
  findMyMatches: () =>
    apiRequest<FindMyMatchesSummaryResponse>('/api/v1/matches/find-mine', {
      method: 'POST',
      timeoutMs: 180000,
    }),
  listLatest: (size = 6, qualifiedOnly = false) =>
    apiRequest<PageResponse<JobMatchItem>>(
      `/api/v1/matches?size=${size}${qualifiedOnly ? '&qualifiedOnly=true' : ''}`
    ),
  search: (params: MatchSearchParams) => {
    const qs = new URLSearchParams();
    if (params.q?.trim()) qs.set('q', params.q.trim());
    if (params.location?.trim()) qs.set('location', params.location.trim());
    if (params.workMode) qs.set('workMode', params.workMode);
    if (params.employmentType) qs.set('employmentType', params.employmentType);
    if (params.confidenceLevel) qs.set('confidenceLevel', params.confidenceLevel);
    if (params.minScore != null) qs.set('minScore', String(params.minScore));
    if (params.qualifiedOnly) qs.set('qualifiedOnly', 'true');
    if (params.belowThresholdOnly) qs.set('belowThresholdOnly', 'true');
    if (params.savedOnly) qs.set('savedOnly', 'true');
    if (params.postedAfter) qs.set('postedAfter', params.postedAfter);
    if (params.sortBy) qs.set('sortBy', params.sortBy);
    qs.set('page', String(params.page ?? 0));
    qs.set('size', String(params.size ?? 12));
    return apiRequest<PageResponse<JobMatchItem>>(`/api/v1/matches?${qs.toString()}`);
  },
  rescoreJob: (jobId: string, resumeId?: string | null) =>
    apiRequest<JobMatchItem>(`/api/v1/matches/jobs/${jobId}`, {
      method: 'POST',
      body: resumeId ? { resumeId } : {},
    }),
  analyzeJob: (jobId: string, resumeId?: string | null) =>
    apiRequest<import('./models').JobMatchAnalysisResponse>(`/api/v1/matches/jobs/${jobId}/analyze`, {
      method: 'POST',
      body: resumeId ? { resumeId } : {},
    }),
};

export interface ApplicationSearchParams {
  q?: string;
  status?: ApplicationStatus | '';
  company?: string;
  jobTitle?: string;
  location?: string;
  appliedFrom?: string;
  appliedTo?: string;
  minMatchScore?: number | null;
  maxMatchScore?: number | null;
  resumeId?: string;
  employmentType?: string;
  workMode?: string;
  hasUpcomingInterviews?: boolean;
  hasPendingFollowUp?: boolean;
  page?: number;
  size?: number;
  sort?: string;
}

export const applicationsApi = {
  listRecent: (size = 5) =>
    apiRequest<PageResponse<ApplicationItem>>(`/api/v1/applications?size=${size}&sort=updatedAt,desc`),
  list: (params: ApplicationSearchParams = {}) => {
    const qs = new URLSearchParams();
    if (params.q?.trim()) qs.set('q', params.q.trim());
    if (params.status) qs.set('status', params.status);
    if (params.company?.trim()) qs.set('company', params.company.trim());
    if (params.jobTitle?.trim()) qs.set('jobTitle', params.jobTitle.trim());
    if (params.location?.trim()) qs.set('location', params.location.trim());
    if (params.appliedFrom) qs.set('appliedFrom', params.appliedFrom);
    if (params.appliedTo) qs.set('appliedTo', params.appliedTo);
    if (params.minMatchScore != null) qs.set('minMatchScore', String(params.minMatchScore));
    if (params.maxMatchScore != null) qs.set('maxMatchScore', String(params.maxMatchScore));
    if (params.resumeId) qs.set('resumeId', params.resumeId);
    if (params.employmentType) qs.set('employmentType', params.employmentType);
    if (params.workMode) qs.set('workMode', params.workMode);
    if (params.hasUpcomingInterviews) qs.set('hasUpcomingInterviews', 'true');
    if (params.hasPendingFollowUp) qs.set('hasPendingFollowUp', 'true');
    qs.set('page', String(params.page ?? 0));
    qs.set('size', String(params.size ?? 20));
    if (params.sort) qs.set('sort', params.sort);
    return apiRequest<PageResponse<ApplicationItem>>(`/api/v1/applications?${qs.toString()}`);
  },
  statistics: () => apiRequest<ApplicationStatisticsResponse>('/api/v1/applications/statistics'),
  getById: (id: string) => apiRequest<ApplicationItem>(`/api/v1/applications/${id}`),
  create: (body: CreateApplicationRequest) =>
    apiRequest<ApplicationItem>('/api/v1/applications', { method: 'POST', body }),
  update: (id: string, body: UpdateApplicationRequest) =>
    apiRequest<ApplicationItem>(`/api/v1/applications/${id}`, { method: 'PATCH', body }),
  markApplied: (id: string, body: MarkAppliedRequest = {}) =>
    apiRequest<ApplicationItem>(`/api/v1/applications/${id}/mark-applied`, { method: 'POST', body }),
  updateStatus: (id: string, body: StatusUpdateRequest) =>
    apiRequest<ApplicationItem>(`/api/v1/applications/${id}/status`, { method: 'PATCH', body }),
  history: (id: string) => apiRequest<ApplicationEventItem[]>(`/api/v1/applications/${id}/history`),
  interviews: (id: string) => apiRequest<InterviewRoundItem[]>(`/api/v1/applications/${id}/interviews`),
  allInterviews: () => apiRequest<InterviewRoundItem[]>('/api/v1/applications/interviews'),
  createInterview: (appId: string, body: CreateInterviewRoundRequest) =>
    apiRequest<InterviewRoundItem>(`/api/v1/applications/${appId}/interviews`, { method: 'POST', body }),
  updateInterview: (appId: string, roundId: string, body: UpdateInterviewRoundRequest) =>
    apiRequest<InterviewRoundItem>(`/api/v1/applications/${appId}/interviews/${roundId}`, { method: 'PATCH', body }),
  recruiter: (id: string) => apiRequest<RecruiterItem>(`/api/v1/applications/${id}/recruiter`),
  allRecruiters: () => apiRequest<RecruiterItem[]>('/api/v1/applications/recruiters'),
  upsertRecruiter: (appId: string, body: RecruiterRequest) =>
    apiRequest<RecruiterItem>(`/api/v1/applications/${appId}/recruiter`, { method: 'PUT', body }),
  offer: (id: string) => apiRequest<OfferItem>(`/api/v1/applications/${id}/offer`),
  allOffers: () => apiRequest<OfferItem[]>('/api/v1/applications/offers'),
  upsertOffer: (appId: string, body: OfferRequest) =>
    apiRequest<OfferItem>(`/api/v1/applications/${appId}/offer`, { method: 'PUT', body }),
  upcomingInterviews: () => apiRequest<InterviewRoundItem[]>('/api/v1/applications/upcoming-interviews'),
};

export interface SavedJobSearchParams {
  q?: string;
  status?: 'ACTIVE' | 'EXPIRED' | '';
  applied?: boolean;
  sortBy?: 'saved_desc' | 'company_asc' | 'title_asc';
  page?: number;
  size?: number;
}

export const savedJobsApi = {
  list: (size = 20, page = 0) =>
    apiRequest<PageResponse<SavedJobItem>>(`/api/v1/saved-jobs?page=${page}&size=${Math.min(size, 100)}`),
  search: (params: SavedJobSearchParams = {}) => {
    const qs = new URLSearchParams();
    if (params.q?.trim()) qs.set('q', params.q.trim());
    if (params.status) qs.set('status', params.status);
    if (params.applied !== undefined) qs.set('applied', String(params.applied));
    if (params.sortBy) qs.set('sortBy', params.sortBy);
    qs.set('page', String(params.page ?? 0));
    qs.set('size', String(Math.min(Math.max(1, params.size ?? 12), 100)));
    return apiRequest<PageResponse<SavedJobItem>>(`/api/v1/saved-jobs?${qs.toString()}`);
  },
  lookupStatus: (jobIds: string[]) => {
    if (jobIds.length === 0) return Promise.resolve([] as string[]);
    const unique = Array.from(new Set(jobIds)).slice(0, 100);
    const qs = new URLSearchParams();
    unique.forEach((id) => qs.append('jobIds', id));
    return apiRequest<string[]>(`/api/v1/saved-jobs/status?${qs.toString()}`);
  },
  save: (jobId: string) => apiRequest<SavedJobItem>('/api/v1/saved-jobs', { method: 'POST', body: { jobId } }),
  remove: (jobId: string) => apiRequest<void>(`/api/v1/saved-jobs/${jobId}`, { method: 'DELETE' }),
};

export interface JobSearchParams {
  q?: string;
  companyId?: string;
  location?: string;
  roleCategories?: string[];
  employmentType?: string;
  workMode?: string;
  postedAfter?: string;
  fresherOnly?: boolean;
  page?: number;
  size?: number;
  sort?: string;
}

export const jobsApi = {
  search: (params: JobSearchParams) => {
    const qs = new URLSearchParams();
    if (params.q?.trim()) qs.set('q', params.q.trim());
    if (params.companyId?.trim()) qs.set('companyId', params.companyId.trim());
    if (params.location?.trim()) qs.set('location', params.location.trim());
    if (params.roleCategories?.length) {
      params.roleCategories.forEach((rc) => qs.append('roleCategories', rc));
    }
    if (params.employmentType) qs.set('employmentType', params.employmentType);
    if (params.workMode) qs.set('workMode', params.workMode);
    if (params.postedAfter) qs.set('postedAfter', params.postedAfter);
    if (params.fresherOnly) qs.set('fresherOnly', 'true');
    qs.set('page', String(params.page ?? 0));
    qs.set('size', String(params.size ?? 12));
    if (params.sort) qs.set('sort', params.sort);
    if (params.sort) qs.append('sort', 'id,asc');
    return apiRequest<PageResponse<PublicJobSummaryItem>>(`/api/v1/jobs?${qs.toString()}`);
  },
  eligible: (page = 0, size = 12) =>
    apiRequest<PageResponse<EligibleJobItem>>(`/api/v1/jobs/eligible?page=${page}&size=${size}&sort=postedAt,desc`),
  getById: (jobId: string) => apiRequest<PublicJobDetailItem>(`/api/v1/jobs/${jobId}`),
};

export interface NotificationListParams {
  unreadOnly?: boolean;
  category?: 'ALL' | 'BEST_MATCHES' | 'CLOSING_SOON' | 'CAREER_UPDATES' | 'ACCOUNT_SECURITY' | string;
  q?: string;
  page?: number;
  size?: number;
}

export const notificationsApi = {
  list: (size = 8) => apiRequest<PageResponse<NotificationItem>>(`/api/v1/notifications?size=${size}`),
  search: (params: NotificationListParams = {}) => {
    const qs = new URLSearchParams();
    if (params.unreadOnly !== undefined) qs.set('unreadOnly', String(params.unreadOnly));
    if (params.category && params.category !== 'ALL') qs.set('category', params.category);
    if (params.q?.trim()) qs.set('q', params.q.trim());
    qs.set('page', String(params.page ?? 0));
    qs.set('size', String(Math.min(Math.max(1, params.size ?? 20), 100)));
    return apiRequest<PageResponse<NotificationItem>>(`/api/v1/notifications?${qs.toString()}`);
  },
  summary: () =>
    apiRequest<import('./models').NotificationSummaryResponse>('/api/v1/notifications/summary'),
  reconcilePreview: () =>
    apiRequest<import('./models').NotificationReconciliationResult>('/api/v1/notifications/reconcile/preview'),
  reconcile: () =>
    apiRequest<import('./models').NotificationReconciliationResult>('/api/v1/notifications/reconcile', {
      method: 'POST',
    }),
  unreadCount: () => apiRequest<{ unreadCount: number }>('/api/v1/notifications/unread-count'),
  getById: (id: string) => apiRequest<NotificationItem>(`/api/v1/notifications/${id}`),
  markRead: (id: string) => apiRequest<NotificationItem>(`/api/v1/notifications/${id}/read`, { method: 'PATCH' }),
  markAllRead: () => apiRequest<{ markedCount: number }>('/api/v1/notifications/read-all', { method: 'PATCH' }),
  getPreferences: () =>
    apiRequest<import('./models').NotificationPreferenceDto>('/api/v1/notifications/preferences'),
  updatePreferences: (body: import('./models').NotificationPreferenceDto) =>
    apiRequest<import('./models').NotificationPreferenceDto>('/api/v1/notifications/preferences', {
      method: 'PUT',
      body,
    }),
};

export const analyticsApi = {
  overview: (queryString: string) =>
    apiRequest<import('./models').AnalyticsOverviewResponse>(`/api/v1/analytics/overview?${queryString}`),
  applications: (queryString: string) =>
    apiRequest<import('./models').AnalyticsApplicationsResponse>(`/api/v1/analytics/applications?${queryString}`),
  interviews: (queryString: string) =>
    apiRequest<import('./models').AnalyticsInterviewsResponse>(`/api/v1/analytics/interviews?${queryString}`),
  resumes: (queryString: string) =>
    apiRequest<import('./models').AnalyticsResumesResponse>(`/api/v1/analytics/resumes?${queryString}`),
  skills: (queryString: string) =>
    apiRequest<import('./models').AnalyticsSkillsResponse>(`/api/v1/analytics/skills?${queryString}`),
  companies: (queryString: string) =>
    apiRequest<import('./models').AnalyticsCompaniesResponse>(`/api/v1/analytics/companies?${queryString}`),
  insights: (queryString: string) =>
    apiRequest<import('./models').AnalyticsInsightsResponse>(`/api/v1/analytics/insights?${queryString}`),
};

export const companiesApi = {
  list: (queryString: string) =>
    apiRequest<import('./models').CompanyDirectoryResponse>(`/api/v1/companies?${queryString}`),
  filters: () =>
    apiRequest<import('./models').CompanyFilterOptionsResponse>('/api/v1/companies/filters'),
  detail: (companyId: string) =>
    apiRequest<import('./models').CompanyDetailResponse>(`/api/v1/companies/${companyId}`),
  insights: (companyId: string) =>
    apiRequest<import('./models').CompanyInsightsResponse>(`/api/v1/companies/${companyId}/insights`),
  history: (companyId: string) =>
    apiRequest<import('./models').CompanyHistoryResponse>(`/api/v1/companies/${companyId}/history`),
};
