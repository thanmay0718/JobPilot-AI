import { apiRequest, type PageResponse } from './client';
import type {
  ApplicationItem,
  AuthResponse,
  DashboardSummaryResponse,
  EducationRequest,
  EducationResponse,
  EmailVerificationRequestResult,
  EligibleJobItem,
  FullProfileResponse,
  InterviewRoundItem,
  JobMatchItem,
  JobPreferencesRequest,
  JobPreferencesResponse,
  LoginRequest,
  NotificationItem,
  OnboardingStatusResponse,
  ProfileUpdateRequest,
  PublicJobDetailItem,
  PublicJobSummaryItem,
  RegisterRequest,
  ResumeParseResponse,
  ResumeResponse,
  SavedJobItem,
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
  remove: (id: string) => apiRequest<void>(`/api/v1/profile/resume/${id}`, { method: 'DELETE' }),
};

export const dashboardApi = {
  summary: () => apiRequest<DashboardSummaryResponse>('/api/v1/dashboard/summary'),
};

export const matchesApi = {
  listLatest: (size = 6, qualifiedOnly = false) =>
    apiRequest<PageResponse<JobMatchItem>>(
      `/api/v1/matches?size=${size}${qualifiedOnly ? '&qualifiedOnly=true' : ''}`
    ),
};

export const applicationsApi = {
  listRecent: (size = 5) =>
    apiRequest<PageResponse<ApplicationItem>>(`/api/v1/applications?size=${size}&sort=updatedAt,desc`),
  upcomingInterviews: () => apiRequest<InterviewRoundItem[]>('/api/v1/applications/upcoming-interviews'),
};

export const savedJobsApi = {
  list: (size = 100) => apiRequest<PageResponse<SavedJobItem>>(`/api/v1/saved-jobs?size=${size}`),
  save: (jobId: string) => apiRequest<SavedJobItem>('/api/v1/saved-jobs', { method: 'POST', body: { jobId } }),
  remove: (jobId: string) => apiRequest<void>(`/api/v1/saved-jobs/${jobId}`, { method: 'DELETE' }),
};

export interface JobSearchParams {
  q?: string;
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
    return apiRequest<PageResponse<PublicJobSummaryItem>>(`/api/v1/jobs?${qs.toString()}`);
  },
  eligible: (page = 0, size = 12) =>
    apiRequest<PageResponse<EligibleJobItem>>(`/api/v1/jobs/eligible?page=${page}&size=${size}&sort=postedAt,desc`),
  getById: (jobId: string) => apiRequest<PublicJobDetailItem>(`/api/v1/jobs/${jobId}`),
};

export const notificationsApi = {
  list: (size = 8) => apiRequest<PageResponse<NotificationItem>>(`/api/v1/notifications?size=${size}`),
  unreadCount: () => apiRequest<{ unreadCount: number }>('/api/v1/notifications/unread-count'),
  markRead: (id: string) => apiRequest<NotificationItem>(`/api/v1/notifications/${id}/read`, { method: 'PATCH' }),
  markAllRead: () => apiRequest<{ updatedCount: number }>('/api/v1/notifications/read-all', { method: 'PATCH' }),
};
