import { apiRequest } from './client';
import type {
  AuthResponse,
  EducationRequest,
  EducationResponse,
  FullProfileResponse,
  JobPreferencesRequest,
  JobPreferencesResponse,
  LoginRequest,
  OnboardingStatusResponse,
  ProfileUpdateRequest,
  RegisterRequest,
  ResumeParseResponse,
  ResumeResponse,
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
