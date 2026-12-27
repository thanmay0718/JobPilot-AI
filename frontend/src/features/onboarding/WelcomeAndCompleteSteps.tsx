import { Button } from '../../components/ui/Button';
import { JobPilotMark } from '../../components/ui/Icons';
import { FlowLayout } from '../auth/FlowLayout';

export function OnboardingWelcomeStep({
  firstName,
  onStart,
  onSignOut,
}: {
  firstName: string;
  onStart: () => void;
  onSignOut: () => void;
}) {
  return (
    <FlowLayout rightSlot={<Button variant="ghost" size="sm" onClick={onSignOut}>Sign out</Button>}>
      <div className="jp-reveal" style={{ maxWidth: 520, textAlign: 'center', display: 'flex', flexDirection: 'column', alignItems: 'center' }}>
        <JobPilotMark size={64} />
        <h1 className="jp-welcome__title" style={{ marginTop: 28, fontSize: 'clamp(2.1rem, 4vw, 3.2rem)' }}>
          Welcome, {firstName}.
        </h1>
        <p className="jp-welcome__sub" style={{ marginTop: 14 }}>
          Let's build your career profile. A few details help JobPilot discover opportunities that match your skills and preferences.
        </p>
        <div style={{ marginTop: 32 }}>
          <Button variant="primary" size="lg" onClick={onStart}>
            Set up my profile
          </Button>
        </div>
      </div>
    </FlowLayout>
  );
}

export function OnboardingCompleteStep({
  firstName,
  onOpenWorkspace,
  onSignOut,
}: {
  firstName: string;
  onOpenWorkspace: () => void;
  onSignOut: () => void;
}) {
  return (
    <FlowLayout rightSlot={<Button variant="ghost" size="sm" onClick={onSignOut}>Sign out</Button>}>
      <div className="jp-reveal" style={{ maxWidth: 500, textAlign: 'center', display: 'flex', flexDirection: 'column', alignItems: 'center' }}>
        <div className="jp-check-orb" aria-hidden="true">
          <svg width="38" height="38" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round">
            <path d="M5 13l4 4L19 7" />
          </svg>
        </div>
        <h1 className="jp-welcome__title" style={{ marginTop: 28, fontSize: 'clamp(2rem, 4vw, 3rem)' }}>
          You're all set, {firstName}.
        </h1>
        <p className="jp-welcome__sub" style={{ marginTop: 12 }}>
          Your career profile is ready. Open your workspace to get started.
        </p>
        <div style={{ marginTop: 32 }}>
          <Button variant="primary" size="lg" onClick={onOpenWorkspace}>
            Open my workspace
          </Button>
        </div>
      </div>
    </FlowLayout>
  );
}
