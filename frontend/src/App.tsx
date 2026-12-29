import { Suspense, lazy, useCallback, useEffect, useState } from 'react';
import { useAuth, resolveOnboardingRoute } from './auth/AuthContext';
import { Button } from './components/ui/Button';
import { Modal, ToastRegion, type ToastMessage } from './components/ui/Overlays';
import { EmptyState } from './components/ui/Primitives';
import { LoginScreen } from './features/auth/LoginScreen';
import { RegisterScreen } from './features/auth/RegisterScreen';
import { VerifyEmailScreen } from './features/auth/VerifyEmailScreen';
import { WelcomeScreen } from './features/auth/WelcomeScreen';
import { DashboardPage } from './features/dashboard/DashboardPage';

const AnalyticsPage = lazy(() =>
  import('./features/analytics/AnalyticsPage').then((m) => ({ default: m.AnalyticsPage }))
);
const CompaniesPage = lazy(() =>
  import('./features/companies/CompaniesPage').then((m) => ({ default: m.CompaniesPage }))
);
const ApplicationsPage = lazy(() =>
  import('./features/applications/ApplicationsPage').then((m) => ({ default: m.ApplicationsPage }))
);
const DiscoverJobsPage = lazy(() =>
  import('./features/discover/DiscoverJobsPage').then((m) => ({ default: m.DiscoverJobsPage }))
);
const InterviewsPage = lazy(() =>
  import('./features/interviews/InterviewsPage').then((m) => ({ default: m.InterviewsPage }))
);
const RecommendedJobsPage = lazy(() =>
  import('./features/recommended/RecommendedJobsPage').then((m) => ({ default: m.RecommendedJobsPage }))
);
const ResumesPage = lazy(() =>
  import('./features/resumes/ResumesPage').then((m) => ({ default: m.ResumesPage }))
);
const SavedJobsPage = lazy(() =>
  import('./features/saved/SavedJobsPage').then((m) => ({ default: m.SavedJobsPage }))
);
const NotificationsPage = lazy(() =>
  import('./features/notifications/NotificationsPage').then((m) => ({ default: m.NotificationsPage }))
);
import { SavedJobsProvider } from './state/SavedJobsContext';
import { NotificationProvider } from './state/NotificationContext';
import { EducationStep } from './features/onboarding/EducationStep';
import { PersonalStep } from './features/onboarding/PersonalStep';
import { PreferencesStep } from './features/onboarding/PreferencesStep';
import { ResumeStep } from './features/onboarding/ResumeStep';
import { ReviewStep } from './features/onboarding/ReviewStep';
import { SkillsStep } from './features/onboarding/SkillsStep';
import { OnboardingCompleteStep, OnboardingWelcomeStep } from './features/onboarding/WelcomeAndCompleteSteps';
import { DesignSystemPreview } from './features/preview/DesignSystemPreview';
import { AppShell } from './layouts/AppShell';
import { getFirstName, getInitials, usePathname } from './routing/usePathname';
import { NAV_ITEMS, type NavRouteId } from './types/navigation';
import { companyProfileId } from './features/companies/companyUtils';

export function App() {
  const { user, isAuthenticated, logout } = useAuth();
  const { pathname, direction, navigate } = usePathname();
  const companyId = companyProfileId(pathname);
  const navRoute = companyId ? 'companies' : NAV_ITEMS.find(item => pathname === '/' + item.id)?.id ?? 'overview';
  const setNavRoute = useCallback((route: NavRouteId) => navigate('/' + route), [navigate]);
  const [analyzeJobId, setAnalyzeJobId] = useState<string | null>(null);
  const [commandOpen, setCommandOpen] = useState(false);

  const handleAnalyzeJob = useCallback((jobId: string) => {
    setAnalyzeJobId(jobId);
    setNavRoute('resumes');
  }, [setNavRoute]);
  const [toasts, setToasts] = useState<ToastMessage[]>([]);

  const pushToast = useCallback((text: string, tone: ToastMessage['tone'] = 'default') => {
    const id = String(Date.now() + Math.random());
    setToasts((prev) => [...prev.slice(-2), { id, text, tone }]);
    window.setTimeout(() => {
      setToasts((prev) => prev.filter((t) => t.id !== id));
    }, 3600);
  }, []);

  const handleLogout = useCallback(async () => {
    await logout();
    navigate('/login', { replace: true, direction: 'back' });
  }, [logout, navigate]);

  // Enforce protected route redirection without leaking stale sessions.
  const isPublicPath =
    pathname === '/' ||
    pathname === '/login' ||
    pathname === '/register' ||
    pathname === '/verify-email' ||
    (import.meta.env.DEV && pathname === '/__design-preview');

  useEffect(() => {
    if (!isAuthenticated && !isPublicPath) {
      navigate('/login', { replace: true, direction: 'back' });
    }
  }, [isAuthenticated, isPublicPath, navigate]);

  // Explicit email verification confirmation route (accessible logged in or out).
  if (pathname === '/verify-email') {
    return (
      <VerifyEmailScreen
        onGoHome={() => navigate(isAuthenticated ? '/overview' : '/login', { replace: true })}
      />
    );
  }

  // Dev-only design system preview (never exposed in production builds).
  if (import.meta.env.DEV && pathname === '/__design-preview') {
    return (
      <AppShell
        activeRoute="overview"
        userName="Design Preview"
        userInitials="DP"
        userSubtitle="Dev only · synthetic"
        onSelectRoute={() => {}}
        onOpenCommand={() => {}}
        onSignOut={() => navigate('/')}
        onNotify={(msg) => pushToast(msg)}
      >
        <DesignSystemPreview onNotify={pushToast} />
        <ToastRegion toasts={toasts} onDismiss={(id) => setToasts((prev) => prev.filter((t) => t.id !== id))} />
      </AppShell>
    );
  }

  // Unauthenticated screens.
  if (!isAuthenticated) {
    if (pathname === '/login') {
      return (
        <LoginScreen
          onSuccess={(status) => navigate(resolveOnboardingRoute(status), { replace: true })}
          onGoRegister={() => navigate('/register', { direction: 'forward' })}
          onGoWelcome={() => navigate('/', { direction: 'back' })}
        />
      );
    }
    if (pathname === '/register') {
      return (
        <RegisterScreen
          onSuccess={() => navigate('/onboarding/welcome', { replace: true })}
          onGoLogin={() => navigate('/login', { direction: 'back' })}
          onGoWelcome={() => navigate('/', { direction: 'back' })}
        />
      );
    }
    return (
      <WelcomeScreen
        onGetStarted={() => navigate('/register', { direction: 'forward' })}
        onSignIn={() => navigate('/login', { direction: 'forward' })}
      />
    );
  }

  const firstName = getFirstName(user?.fullName);

  // Authenticated onboarding flow.
  if (pathname === '/onboarding/welcome') {
    return (
      <OnboardingWelcomeStep
        firstName={firstName}
        onStart={() => navigate('/onboarding/personal', { direction: 'forward' })}
        onSignOut={handleLogout}
      />
    );
  }
  if (pathname === '/onboarding/personal') {
    return (
      <PersonalStep
        direction={direction}
        onBack={() => navigate('/onboarding/welcome', { direction: 'back' })}
        onNext={() => navigate('/onboarding/education', { direction: 'forward' })}
        onSignOut={handleLogout}
      />
    );
  }
  if (pathname === '/onboarding/education') {
    return (
      <EducationStep
        direction={direction}
        onBack={() => navigate('/onboarding/personal', { direction: 'back' })}
        onNext={() => navigate('/onboarding/skills', { direction: 'forward' })}
        onSignOut={handleLogout}
      />
    );
  }
  if (pathname === '/onboarding/skills') {
    return (
      <SkillsStep
        direction={direction}
        onBack={() => navigate('/onboarding/education', { direction: 'back' })}
        onNext={() => navigate('/onboarding/preferences', { direction: 'forward' })}
        onSignOut={handleLogout}
      />
    );
  }
  if (pathname === '/onboarding/preferences') {
    return (
      <PreferencesStep
        direction={direction}
        onBack={() => navigate('/onboarding/skills', { direction: 'back' })}
        onNext={() => navigate('/onboarding/resume', { direction: 'forward' })}
        onSignOut={handleLogout}
      />
    );
  }
  if (pathname === '/onboarding/resume') {
    return (
      <ResumeStep
        direction={direction}
        onBack={() => navigate('/onboarding/preferences', { direction: 'back' })}
        onNext={() => navigate('/onboarding/review', { direction: 'forward' })}
        onSignOut={handleLogout}
      />
    );
  }
  if (pathname === '/onboarding/review') {
    return (
      <ReviewStep
        direction={direction}
        onBack={() => navigate('/onboarding/resume', { direction: 'back' })}
        onEditStep={(p) => navigate(p, { direction: 'back' })}
        onComplete={() => navigate('/onboarding/complete', { replace: true, direction: 'forward' })}
        onSignOut={handleLogout}
      />
    );
  }
  if (pathname === '/onboarding/complete') {
    return (
      <OnboardingCompleteStep
        firstName={firstName}
        onOpenWorkspace={() => navigate('/overview', { replace: true, direction: 'forward' })}
        onSignOut={handleLogout}
      />
    );
  }

  // Protected Overview landing — real personalized dashboard.
  const activeNav = NAV_ITEMS.find((i) => i.id === navRoute) ?? NAV_ITEMS[0]!;

  return (
    <SavedJobsProvider>
      <NotificationProvider>
      <AppShell
        activeRoute={navRoute}
        userName={user?.fullName ?? 'Candidate'}
        userInitials={getInitials(user?.fullName)}
        userSubtitle={user?.email ?? ''}
        onSelectRoute={setNavRoute}
        onOpenCommand={() => setCommandOpen(true)}
        onSignOut={handleLogout}
        onNotify={(msg) => pushToast(msg)}
      >
        <Suspense fallback={<div className="jp-analytics__skeleton" style={{ height: 260 }} aria-label="Loading workspace section" />}>
          {navRoute === 'overview' ? (
            <DashboardPage
              onNavigateOnboarding={(path) => navigate(path, { direction: 'forward' })}
              onNotify={pushToast}
            />
          ) : navRoute === 'discover' ? (
            <DiscoverJobsPage onNotify={pushToast} />
          ) : navRoute === 'recommended' ? (
            <RecommendedJobsPage
              onNavigateOnboarding={(path) => navigate(path, { direction: 'forward' })}
              onNavigateDiscover={() => setNavRoute('discover')}
              onAnalyzeJob={handleAnalyzeJob}
              onNavigateApplications={() => setNavRoute('applications')}
              onNotify={pushToast}
            />
          ) : navRoute === 'saved' ? (
            <SavedJobsPage
              onNavigateDiscover={() => setNavRoute('discover')}
              onNavigateApplications={() => setNavRoute('applications')}
              onNotify={pushToast}
            />
          ) : navRoute === 'applications' ? (
            <ApplicationsPage
              onNavigateSaved={() => setNavRoute('saved')}
              onNavigateDiscover={() => setNavRoute('discover')}
              onNotify={pushToast}
            />
          ) : navRoute === 'interviews' ? (
            <InterviewsPage
              onNavigateApplications={() => setNavRoute('applications')}
              onNotify={pushToast}
            />
          ) : navRoute === 'resumes' ? (
            <ResumesPage
              initialJobId={analyzeJobId}
              onClearInitialJob={() => setAnalyzeJobId(null)}
              onNotify={pushToast}
            />
          ) : navRoute === 'analytics' ? (
            <AnalyticsPage onNavigateRoute={setNavRoute} onNotify={pushToast} />
          ) : navRoute === 'companies' ? (
            <CompaniesPage
              key={user?.id}
              selectedCompanyId={companyId}
              onSelectCompany={(id) => navigate(id ? '/companies/' + id : '/companies')}
              onAnalyzeJob={handleAnalyzeJob}
              onNavigateApplications={() => setNavRoute('applications')}
              onNotify={pushToast}
            />
          ) : navRoute === 'notifications' ? (
            <NotificationsPage
              key={user?.id}
              onNavigateRecommended={() => setNavRoute('recommended')}
              onNavigateApplications={() => setNavRoute('applications')}
              onAnalyzeJob={handleAnalyzeJob}
              onNotify={pushToast}
            />
          ) : (
            <div className="jp-reveal">
              <EmptyState
                title={`${activeNav.label} is coming soon`}
                description="Your account and profile are saved securely. This workspace view will be enabled in the next release."
                actionLabel="Return to Overview"
                onAction={() => setNavRoute('overview')}
              />
            </div>
          )}
        </Suspense>

        <Modal
          open={commandOpen}
          onClose={() => setCommandOpen(false)}
          title="Command Palette"
          description="Jump quickly across your workspace (Ctrl+K)."
          footer={<Button variant="secondary" onClick={() => setCommandOpen(false)}>Close</Button>}
        >
          <div className="jp-stack" style={{ gap: 6 }}>
            {NAV_ITEMS.map((item) => (
              <button
                key={item.id}
                type="button"
                className="jp-dropdown__item"
                onClick={() => {
                  setNavRoute(item.id);
                  setCommandOpen(false);
                }}
              >
                <span>{item.label}</span>
                <span style={{ fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>
                  {item.implemented ? 'Available' : 'Planned'}
                </span>
              </button>
            ))}
          </div>
        </Modal>

        <ToastRegion toasts={toasts} onDismiss={(id) => setToasts((prev) => prev.filter((t) => t.id !== id))} />
      </AppShell>
      </NotificationProvider>
    </SavedJobsProvider>
  );
}
