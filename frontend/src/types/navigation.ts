export type NavRouteId =
  | 'overview'
  | 'discover'
  | 'recommended'
  | 'saved'
  | 'applications'
  | 'interviews'
  | 'resumes'
  | 'analytics'
  | 'companies'
  | 'notifications'
  | 'settings';

export interface NavItemConfig {
  id: NavRouteId;
  label: string;
  group: 'Workspace' | 'Career' | 'System';
  badge?: string;
  implemented: boolean;
}

export const NAV_ITEMS: NavItemConfig[] = [
  { id: 'overview', label: 'Overview', group: 'Workspace', implemented: true },
  { id: 'discover', label: 'Discover Jobs', group: 'Workspace', implemented: false },
  { id: 'recommended', label: 'Recommended Jobs', group: 'Workspace', implemented: false },
  { id: 'saved', label: 'Saved Jobs', group: 'Workspace', implemented: false },
  { id: 'applications', label: 'Applications', group: 'Career', implemented: false },
  { id: 'interviews', label: 'Interviews', group: 'Career', implemented: false },
  { id: 'resumes', label: 'Resumes', group: 'Career', implemented: false },
  { id: 'analytics', label: 'Analytics', group: 'Career', implemented: false },
  { id: 'companies', label: 'Companies', group: 'Career', implemented: false },
  { id: 'notifications', label: 'Notifications', group: 'System', implemented: false },
  { id: 'settings', label: 'Settings', group: 'System', implemented: false },
];
