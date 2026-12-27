import { useCallback, useEffect, useState } from 'react';
import { useAuth } from './auth/AuthContext';
import { Button } from './components/ui/Button';
import { Modal, ToastRegion, type ToastMessage } from './components/ui/Overlays';
import { Badge, EmptyState, ProgressBar } from './components/ui/Primitives';
import { LoginScreen } from './features/auth/LoginScreen';
import { RegisterScreen } from './features/auth/RegisterScreen';
import { WelcomeScreen } from './features/auth/WelcomeScreen';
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

export function App() {
  const { user, isAuthenticated, onboardingStatus, logout } = useAuth();
  const { pathname, direction, navigate } = usePathname();
  const [navRoute, setNavRoute] = useState<NavRouteId>('overview');
  const [commandOpen, setCommandOpen] = useState(false);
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
    (import.meta.env.DEV && pathname === '/__design-preview');

  useEffect(() => {
    if (!isAuthenticated && !isPublicPath) {
      navigate('/login', { replace: true, direction: 'back' });
    }
  }, [isAuthenticated, isPublicPath, navigate]);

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
          onSuccess={(done) => navigate(done ? '/overview' : '/onboarding/welcome', { replace: true })}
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

  // Protected Overview landing (real authenticated user data only, zero synthetic stats).
  const activeNav = NAV_ITEMS.find((i) => i.id === navRoute) ?? NAV_ITEMS[0]!;
  const completionPct = onboardingStatus?.profileCompletionPercentage ?? 0;

  return (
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
      {navRoute === 'overview' ? (
        <div className="jp-reveal">
          <div className="jp-hero-row">
            <div>
              <h2 className="jp-page-title">Welcome, {firstName}.</h2>
              <p className="jp-page-subtitle">
                Your JobPilot AI workspace is ready. Signed in as {user?.email}.
              </p>
            </div>
            <div className="jp-row">
              {!onboardingStatus?.onboardingCompleted ? (
                <Button variant="primary" onClick={() => navigate('/onboarding/personal')}>
                  Continue onboarding
                </Button>
              ) : (
                <Button variant="secondary" onClick={() => navigate('/onboarding/review')}>
                  Review profile
                </Button>
              )}
            </div>
          </div>

          <div className="jp-card" style={{ maxWidth: 560 }}>
            <div className="jp-row-between" style={{ marginBottom: 10 }}>
              <span style={{ fontSize: 'var(--text-support)', fontWeight: 500 }}>Profile completeness</span>
              <Badge tone={onboardingStatus?.onboardingCompleted ? 'positive' : 'accent'}>
                {onboardingStatus?.onboardingCompleted ? 'Onboarding complete' : 'In progress'}
              </Badge>
            </div>
            <ProgressBar value={completionPct} tone={onboardingStatus?.onboardingCompleted ? 'positive' : 'accent'} />
            <p style={{ marginTop: 10, fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
              {completionPct}% complete (verified by server). Live job feeds, matching breakdown, and application tracking views are scheduled next.
            </p>
          </div>
        </div>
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
  );
}
