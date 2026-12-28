/**
 * Centralized API client for the Spring Boot backend.
 * Uses relative same-origin `/api` requests in local dev (Vite proxy -> :8080).
 * Never persists credentials to browser storage and never logs tokens or payloads.
 */
import type { AuthResponse } from './models';

const configuredOrigin = (import.meta.env.VITE_API_BASE_URL as string | undefined)?.trim();
export const API_BASE_URL: string = configuredOrigin
  ? configuredOrigin.replace(/\/$/, '')
  : '';

export interface ApiErrorPayload {
  timestamp: string;
  status: number;
  error: string;
  message: string;
  path: string;
  details: string[];
}

export interface PageResponse<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
  first: boolean;
  last: boolean;
  empty: boolean;
}

export class ApiError extends Error {
  readonly status: number;
  readonly details: string[];

  constructor(status: number, message: string, details: string[] = []) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.details = details;
  }
}

interface TokenBridge {
  getAccessToken: () => string | null;
  getGeneration: () => number;
  refreshSession: (expectedGen: number) => Promise<string | null>;
}

let bridge: TokenBridge | null = null;
let inFlightRefresh: { gen: number; promise: Promise<string | null> } | null = null;

export function registerTokenBridge(next: TokenBridge | null) {
  bridge = next;
  inFlightRefresh = null;
}

async function runSingleFlightRefresh(expectedGen: number): Promise<string | null> {
  if (!bridge || bridge.getGeneration() !== expectedGen) return null;
  if (!inFlightRefresh || inFlightRefresh.gen !== expectedGen) {
    const promise = bridge.refreshSession(expectedGen).finally(() => {
      if (inFlightRefresh?.promise === promise) {
        inFlightRefresh = null;
      }
    });
    inFlightRefresh = { gen: expectedGen, promise };
  }
  return inFlightRefresh.promise;
}

export interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE';
  body?: unknown;
  formData?: FormData;
  auth?: boolean;
  timeoutMs?: number;
  _retried?: boolean;
}

export async function apiRequest<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const { method = 'GET', body, formData, auth = true, timeoutMs = 25000, _retried = false } = options;
  const url = `${API_BASE_URL}${path}`;
  const headers = new Headers();

  const requestGen = auth && bridge ? bridge.getGeneration() : -1;
  if (auth && bridge) {
    const token = bridge.getAccessToken();
    if (token) {
      headers.set('Authorization', `Bearer ${token}`);
    }
  }
  if (!formData && body !== undefined) {
    headers.set('Content-Type', 'application/json');
  }

  const controller = new AbortController();
  const timer = window.setTimeout(() => controller.abort(), timeoutMs);

  let response: Response;
  try {
    response = await fetch(url, {
      method,
      headers,
      body: formData ?? (body !== undefined ? JSON.stringify(body) : undefined),
      signal: controller.signal,
    });
  } catch (err) {
    window.clearTimeout(timer);
    if (err instanceof DOMException && err.name === 'AbortError') {
      throw new ApiError(0, 'Request timed out. Please try again.');
    }
    throw new ApiError(0, 'Unable to reach the JobPilot AI server. Please check your connection.');
  }
  window.clearTimeout(timer);

  if (response.status === 401 && auth && !_retried && bridge) {
    if (bridge.getGeneration() !== requestGen) {
      throw new ApiError(401, 'Your session changed. Please try again.');
    }
    const refreshed = await runSingleFlightRefresh(requestGen);
    if (refreshed && bridge.getGeneration() === requestGen) {
      return apiRequest<T>(path, { ...options, _retried: true });
    }
  }

  if (response.status === 204) {
    return undefined as T;
  }

  const contentType = response.headers.get('content-type') ?? '';
  const isJson = contentType.includes('application/json');

  if (!response.ok) {
    if (isJson) {
      try {
        const payload = (await response.json()) as Partial<ApiErrorPayload>;
        throw new ApiError(
          response.status,
          payload.message || 'Something went wrong. Please try again.',
          Array.isArray(payload.details) ? payload.details : []
        );
      } catch (e) {
        if (e instanceof ApiError) throw e;
      }
    }
    throw new ApiError(response.status, 'Request could not be completed. Please try again.');
  }

  if (!isJson) {
    return undefined as T;
  }
  return (await response.json()) as T;
}

export async function apiRequestBlob(path: string, _retried = false): Promise<Blob> {
  const url = `${API_BASE_URL}${path}`;
  const headers = new Headers();
  const requestGen = bridge ? bridge.getGeneration() : -1;
  if (bridge) {
    const token = bridge.getAccessToken();
    if (token) headers.set('Authorization', `Bearer ${token}`);
  }
  const response = await fetch(url, { method: 'GET', headers });
  if (response.status === 401 && !_retried && bridge) {
    if (bridge.getGeneration() !== requestGen) {
      throw new ApiError(401, 'Your session changed. Please try again.');
    }
    const refreshed = await runSingleFlightRefresh(requestGen);
    if (refreshed && bridge.getGeneration() === requestGen) {
      return apiRequestBlob(path, true);
    }
  }
  if (!response.ok) {
    throw new ApiError(response.status, 'Document could not be downloaded.');
  }
  return response.blob();
}

export async function rawRefreshToken(refreshToken: string): Promise<AuthResponse> {
  return apiRequest<AuthResponse>('/api/v1/auth/refresh', {
    method: 'POST',
    body: { refreshToken },
    auth: false,
    _retried: true,
  });
}
