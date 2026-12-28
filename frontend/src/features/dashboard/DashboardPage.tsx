import { useCallback, useEffect, useState } from 'react';
import { ApiError } from '../../api/client';
import type {
  ApplicationItem,
  DashboardSummaryResponse,
  EmailVerificationRequestResult,
  FullProfileResponse,
  InterviewRoundItem,
  JobMatchItem,
} from '../../api/models';
import { applicationsApi, authApi, dashboardApi, matchesApi, profileApi, resumeApi } from '../../api/services';
import { useSavedJobs } from '../../state/SavedJobsContext';
import { useAuth } from '../../auth/AuthContext';
import { Button } from '../../components/ui/Button';
import { ArrowUpRightIcon } from '../../components/ui/Icons';
import { MatchRing } from '../../components/ui/MatchRing';
import { Badge, EmptyState, ErrorState, ProgressBar, Skeleton, StatCard } from '../../components/ui/Primitives';
import { TiltCard } from '../../components/ui/TiltCard';
import { getFirstName } from '../../routing/usePathname';

function getGreeting(): string {
  const hour = new Date().getHours();
  if (hour < 12) return 'Good morning';
  if (hour < 18) return 'Good afternoon';
  return 'Good evening';
}

function statusTone(status: string): 'positive' | 'accent' | 'warning' | 'negative' | 'neutral' {
  switch (status) {
    case 'SHORTLISTED':
    case 'OFFER':
    case 'OFFER_ACCEPTED':
      return 'positive';
    case 'INTERVIEW':
    case 'ASSESSMENT':
      return 'accent';
    case 'UNDER_REVIEW':
    case 'PENDING_APPROVAL':
      return 'warning';
    case 'REJECTED':
    case 'OFFER_DECLINED':
    case 'WITHDRAWN':
      return 'negative';
    default:
      return 'neutral';
  }
}

function formatDateTime(iso: string | null, tz = 'Asia/Kolkata'): string {
  if (!iso) return 'Schedule pending';
  try {
    return new Intl.DateTimeFormat('en-IN', {
      dateStyle: 'medium',
      timeStyle: 'short',
      timeZone: tz,
    }).format(new Date(iso));
  } catch {
    return new Date(iso).toLocaleString();
  }
}

function maskEmail(email?: string | null): string {
  if (!email || !email.includes('@')) return '***';
  const [local, domain] = email.split('@');
  if (!local || local.length <= 1) return `*@${domain}`;
  return `${local[0]}*****@${domain}`;
}

export function DashboardPage({
  onNavigateOnboarding,
  onNotify,
}: {
  onNavigateOnboarding: (path: string) => void;
  onNotify: (text: string, tone?: 'default' | 'positive' | 'warning' | 'negative') => void;
}) {
  const { user, setOnboardingStatus } = useAuth();
  const firstName = getFirstName(user?.fullName);

  const [summary, setSummary] = useState<DashboardSummaryResponse | null>(null);
  const [summaryError, setSummaryError] = useState<string | null>(null);
  const [summaryLoading, setSummaryLoading] = useState(true);

  const [matches, setMatches] = useState<JobMatchItem[]>([]);
  const [matchesLoading, setMatchesLoading] = useState(true);
  const [matchesError, setMatchesError] = useState<string | null>(null);

  const [apps, setApps] = useState<ApplicationItem[]>([]);
  const [appsLoading, setAppsLoading] = useState(true);
  const [appsError, setAppsError] = useState<string | null>(null);

  const [interviews, setInterviews] = useState<InterviewRoundItem[]>([]);
  const [interviewsLoading, setInterviewsLoading] = useState(true);

  const [profile, setProfile] = useState<FullProfileResponse | null>(null);
  const [savingJobId, setSavingJobId] = useState<string | null>(null);
  const [retryingParse, setRetryingParse] = useState(false);

  const [verifLoading, setVerifLoading] = useState(false);
  const [verifResult, setVerifResult] = useState<EmailVerificationRequestResult | null>(null);

  const loadSummary = useCallback(async () => {
    setSummaryLoading(true);
    setSummaryError(null);
    try {
      const res = await dashboardApi.summary();
      setSummary(res);
      if (res.onboardingStatus) setOnboardingStatus(res.onboardingStatus);
    } catch (err) {
      setSummaryError(err instanceof ApiError ? err.message : 'Unable to load dashboard metrics.');
    } finally {
      setSummaryLoading(false);
    }
  }, [setOnboardingStatus]);

  const loadMatches = useCallback(async () => {
    setMatchesLoading(true);
    setMatchesError(null);
    try {
      // Request server-filtered QUALIFIED matches only (never promote unqualified matches).
      const page = await matchesApi.listLatest(6, true);
      setMatches((page.content ?? []).filter((m) => !m.stale && m.latest && m.qualificationStatus === 'QUALIFIED'));
    } catch (err) {
      setMatchesError(err instanceof ApiError ? err.message : 'Unable to load job matches.');
    } finally {
      setMatchesLoading(false);
    }
  }, []);

  const loadApps = useCallback(async () => {
    setAppsLoading(true);
    setAppsError(null);
    try {
      const page = await applicationsApi.listRecent(5);
      setApps(page.content ?? []);
    } catch (err) {
      setAppsError(err instanceof ApiError ? err.message : 'Unable to load recent applications.');
    } finally {
      setAppsLoading(false);
    }
  }, []);

  const loadInterviews = useCallback(async () => {
    setInterviewsLoading(true);
    try {
      const list = await applicationsApi.upcomingInterviews();
      setInterviews(Array.isArray(list) ? list.slice(0, 4) : []);
    } catch {
      setInterviews([]);
    } finally {
      setInterviewsLoading(false);
    }
  }, []);

  const loadProfile = useCallback(async () => {
    try {
      const res = await profileApi.get();
      setProfile(res);
    } catch {
      // Non-fatal; profile card shows unavailable state instead of fabricating 0%.
    }
  }, []);

  useEffect(() => {
    loadSummary();
    loadMatches();
    loadApps();
    loadInterviews();
    loadProfile();
  }, [loadSummary, loadMatches, loadApps, loadInterviews, loadProfile]);

  const { toggleSave } = useSavedJobs();

  const handleSaveJob = async (jobId: string) => {
    setSavingJobId(jobId);
    try {
      const res = await toggleSave(jobId);
      if (res.ok) {
        onNotify(res.saved ? 'Job saved to your bookmarks.' : 'Job removed from bookmarks.', res.saved ? 'positive' : 'default');
      } else if (res.error) {
        onNotify(res.error, 'negative');
      }
    } finally {
      setSavingJobId(null);
    }
  };

  const handleRequestVerification = async () => {
    setVerifLoading(true);
    try {
      const res = await authApi.requestEmailVerification();
      setVerifResult(res);
      onNotify(res.message, res.liveDeliveryEnabled ? 'positive' : 'warning');
    } catch (err) {
      onNotify(err instanceof ApiError ? err.message : 'Unable to request verification right now.', 'negative');
    } finally {
      setVerifLoading(false);
    }
  };

  const handleRetryParse = async (resumeId: string) => {
    setRetryingParse(true);
    try {
      const res = await resumeApi.parse(resumeId);
      await loadProfile();
      await loadSummary();
      await loadMatches();
      if (res.parseStatus === 'PARSED') {
        onNotify('Resume parsed successfully.', 'positive');
      } else {
        onNotify(res.errorSummary || 'Resume parsing could not extract readable content.', 'warning');
      }
    } catch (err) {
      onNotify(err instanceof ApiError ? err.message : 'Resume processing service is temporarily unavailable.', 'negative');
    } finally {
      setRetryingParse(false);
    }
  };

  const topMatch = matches[0] ?? null;
  const stats = summary?.applicationStats;
  const completionPct = summary?.onboardingStatus?.profileCompletionPercentage ?? null;
  const resumes = profile?.resumes ?? [];
  const activeResume = resumes.find((r) => r.primary) ?? resumes[0] ?? null;

  const contextLine = summaryLoading
    ? 'Loading your personalized career workspace…'
    : summaryError
      ? 'Summary metrics are temporarily unavailable. Independent workspace sections remain usable below.'
      : summary && summary.qualifiedMatches > 0
        ? `You have ${summary.qualifiedMatches} qualified match${summary.qualifiedMatches === 1 ? '' : 'es'} ready to explore.`
        : summary && summary.eligibleOpportunities > 0
          ? `${summary.eligibleOpportunities} eligible opening${summary.eligibleOpportunities === 1 ? '' : 's'} match your preferences.`
          : 'Your workspace is ready. Discoveries will appear here as matching roles are collected.';

  const matchedSkills = topMatch?.skills?.matchedRequired ?? [];
  const missingRequired = topMatch?.skills?.missingRequired ?? [];

  return (
    <div>
      {/* Personalized Header */}
      <div className="jp-hero-row jp-reveal">
        <div>
          <h2 className="jp-page-title">
            {getGreeting()}, {firstName}.
          </h2>
          <p className="jp-page-subtitle">{contextLine}</p>
        </div>
        <div className="jp-row">
          <Button variant="secondary" size="sm" onClick={() => onNavigateOnboarding('/onboarding/review')}>
            Review Profile
          </Button>
          <Button
            variant="ghost"
            size="sm"
            onClick={() => {
              loadSummary();
              loadMatches();
              loadApps();
              loadInterviews();
              loadProfile();
            }}
          >
            Refresh
          </Button>
        </div>
      </div>

      {/* Actionable Email Verification Banner */}
      {user && !user.emailVerified ? (
        <div
          className="jp-card jp-reveal"
          style={{
            marginBottom: 20,
            padding: '14px 18px',
            borderColor: 'rgba(255, 159, 10, 0.35)',
            background: 'rgba(255, 159, 10, 0.06)',
          }}
        >
          <div className="jp-row-between" style={{ gap: 16 }}>
            <div>
              <strong style={{ fontSize: 'var(--text-support)', color: '#ffb340' }}>
                Verify your email address
              </strong>
              <p style={{ marginTop: 2, fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                {verifResult
                  ? verifResult.message
                  : `Verify ${maskEmail(user.email)} to receive personalized job alerts and account security notifications.`}
              </p>
            </div>
            <div className="jp-row" style={{ flexShrink: 0 }}>
              <Badge tone="warning">Unverified</Badge>
              <Button variant="secondary" size="sm" loading={verifLoading} onClick={handleRequestVerification}>
                {verifResult ? 'Resend verification' : 'Verify email'}
              </Button>
            </div>
          </div>
        </div>
      ) : null}

      {/* Key Statistics */}
      <section aria-label="Career summary statistics" className="jp-reveal jp-stagger-1">
        {summaryError ? (
          <div className="jp-card" style={{ padding: '16px 20px', borderColor: 'rgba(255,69,58,0.32)' }}>
            <div className="jp-row-between">
              <div>
                <strong style={{ fontSize: 'var(--text-support)', color: '#ff6961' }}>
                  Summary metrics unavailable
                </strong>
                <p style={{ marginTop: 2, fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                  {summaryError}
                </p>
              </div>
              <Button variant="destructive" size="sm" onClick={loadSummary}>
                Retry
              </Button>
            </div>
          </div>
        ) : summaryLoading ? (
          <div className="jp-grid-stats">
            {[0, 1, 2, 3].map((i) => (
              <div key={i} className="jp-card jp-stack">
                <Skeleton width="55%" height={12} />
                <Skeleton width="40%" height={32} />
                <Skeleton width="70%" height={12} />
              </div>
            ))}
          </div>
        ) : (
          <div className="jp-grid-stats">
            <StatCard
              label="Eligible Opportunities"
              value={summary?.eligibleOpportunities ?? 0}
              meta="Matching your saved preferences"
            />
            <StatCard
              label="Qualified Matches"
              value={summary?.qualifiedMatches ?? 0}
              meta="Active non-stale resume matches"
              positive={(summary?.qualifiedMatches ?? 0) > 0}
            />
            <StatCard
              label="Applications Submitted"
              value={stats?.totalSubmitted ?? 0}
              meta={`${stats?.submittedThisWeek ?? 0} submitted this week`}
            />
            <StatCard
              label="Upcoming Interviews"
              value={stats?.upcomingInterviews ?? 0}
              meta={
                stats && stats.upcomingFollowUps > 0
                  ? `${stats.upcomingFollowUps} pending follow-up(s)`
                  : 'Scheduled & rescheduled rounds'
              }
            />
          </div>
        )}
      </section>

      {/* Top Match Spotlight + Profile & Resume Readiness */}
      <section className="jp-section jp-grid-2 jp-reveal jp-stagger-2" aria-label="Top match and profile readiness">
        <div>
          <div className="jp-section__head">
            <h3 className="jp-section__title">Top Match Spotlight</h3>
          </div>
          {matchesError ? (
            <ErrorState title="Could not load matches" description={matchesError} onRetry={loadMatches} />
          ) : matchesLoading ? (
            <div className="jp-card jp-stack">
              <Skeleton width="40%" height={16} />
              <Skeleton width="75%" height={24} />
              <Skeleton width="100%" height={60} />
            </div>
          ) : !topMatch ? (
            <EmptyState
              title="No qualified matches yet"
              description={
                activeResume?.parseStatus === 'FAILED'
                  ? 'Resolving your failed resume parsing may help generate personalized recommendations.'
                  : 'As verified jobs are collected and matched against your parsed resume, your strongest qualified opportunity will appear here.'
              }
            />
          ) : (
            <TiltCard elevated>
              <div className="jp-row-between" style={{ alignItems: 'flex-start' }}>
                <div style={{ minWidth: 0 }}>
                  <div className="jp-row" style={{ marginBottom: 8 }}>
                    <Badge tone="positive" dot>
                      {topMatch.confidenceLevel} confidence
                    </Badge>
                    {topMatch.location ? <Badge tone="neutral">{topMatch.location}</Badge> : null}
                  </div>
                  <h4 style={{ fontSize: 'var(--text-card)', fontWeight: 600 }}>
                    {topMatch.jobTitle || 'Matched Role'}
                  </h4>
                  <p style={{ marginTop: 4, fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
                    {topMatch.companyName || 'Verified Employer'}
                    {topMatch.workMode ? ` · ${topMatch.workMode}` : ''}
                  </p>
                </div>
                <MatchRing score={Number(topMatch.matchScore) || 0} size={80} />
              </div>

              {(matchedSkills.length > 0 || missingRequired.length > 0) ? (
                <div className="jp-row" style={{ marginTop: 18, gap: 6 }}>
                  {matchedSkills.slice(0, 4).map((sk) => (
                    <Badge key={sk} tone="positive">{sk}</Badge>
                  ))}
                  {missingRequired.slice(0, 2).map((sk) => (
                    <Badge key={sk} tone="warning">Missing: {sk}</Badge>
                  ))}
                </div>
              ) : null}

              <div className="jp-row" style={{ marginTop: 22 }}>
                {topMatch.applicationUrl ? (
                  <a
                    href={topMatch.applicationUrl}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="jp-btn jp-btn--primary jp-btn--sm"
                  >
                    Open official posting <ArrowUpRightIcon size={14} />
                  </a>
                ) : null}
                <Button
                  variant="secondary"
                  size="sm"
                  loading={savingJobId === topMatch.jobId}
                  onClick={() => handleSaveJob(topMatch.jobId)}
                >
                  Save job
                </Button>
              </div>
            </TiltCard>
          )}
        </div>

        <div>
          <div className="jp-section__head">
            <h3 className="jp-section__title">Profile &amp; Resume Readiness</h3>
          </div>
          <div className="jp-card jp-stack" style={{ gap: 16 }}>
            <div>
              <div className="jp-row-between" style={{ fontSize: 'var(--text-label)', color: 'var(--text-secondary)', marginBottom: 6 }}>
                <span>Profile completeness (server-verified)</span>
                <span className="jp-tabular">
                  {completionPct !== null ? `${completionPct}%` : summaryLoading ? '…' : 'Unavailable'}
                </span>
              </div>
              <ProgressBar value={completionPct ?? 0} tone={completionPct !== null && completionPct >= 100 ? 'positive' : 'accent'} />
            </div>

            <div className="jp-row-between" style={{ fontSize: 'var(--text-support)' }}>
              <span style={{ color: 'var(--text-secondary)' }}>Active resume</span>
              <span style={{ fontWeight: 500 }}>
                {activeResume ? (
                  <span className="jp-row" style={{ gap: 6 }}>
                    <span>{activeResume.fileName}</span>
                    <Badge tone={activeResume.parseStatus === 'PARSED' ? 'positive' : activeResume.parseStatus === 'FAILED' ? 'warning' : 'neutral'}>
                      {activeResume.parseStatus}
                    </Badge>
                  </span>
                ) : 'Not uploaded'}
              </span>
            </div>

            {activeResume?.parseStatus === 'FAILED' ? (
              <div className="jp-card" style={{ padding: '12px 14px', background: 'rgba(255,159,10,0.06)', borderColor: 'rgba(255,159,10,0.3)' }}>
                <p style={{ fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                  Your resume was uploaded safely, but automatic parsing did not complete. Retry parsing or upload a text-based PDF/DOCX.
                </p>
                <div className="jp-row" style={{ marginTop: 10 }}>
                  <Button variant="secondary" size="sm" loading={retryingParse} onClick={() => handleRetryParse(activeResume.id)}>
                    Retry parsing
                  </Button>
                  <Button variant="ghost" size="sm" onClick={() => onNavigateOnboarding('/onboarding/resume')}>
                    Replace resume
                  </Button>
                </div>
              </div>
            ) : null}

            <div className="jp-row-between" style={{ fontSize: 'var(--text-support)' }}>
              <span style={{ color: 'var(--text-secondary)' }}>Saved technical skills</span>
              <span className="jp-tabular" style={{ fontWeight: 500 }}>
                {profile?.skills?.length ?? 0}
              </span>
            </div>

            <div className="jp-row" style={{ marginTop: 4 }}>
              <Button variant="secondary" size="sm" onClick={() => onNavigateOnboarding('/onboarding/resume')}>
                {activeResume ? 'Manage resume' : 'Upload resume'}
              </Button>
              {completionPct !== null && completionPct < 100 ? (
                <Button variant="accent" size="sm" onClick={() => onNavigateOnboarding('/onboarding/personal')}>
                  Complete profile
                </Button>
              ) : null}
            </div>
          </div>
        </div>
      </section>

      {/* Pipeline + Upcoming Interviews */}
      <section className="jp-section jp-grid-2 jp-reveal jp-stagger-3" aria-label="Application pipeline and interviews">
        <div>
          <div className="jp-section__head">
            <h3 className="jp-section__title">Current Application Status</h3>
          </div>
          <div className="jp-card jp-stack" style={{ gap: 12 }}>
            {stats ? (
              <>
                {[
                  { label: 'Under Review', value: stats.underReview, tone: 'warning' as const },
                  { label: 'Shortlisted', value: stats.shortlisted, tone: 'positive' as const },
                  { label: 'Pending Assessments', value: stats.assessmentsPending, tone: 'accent' as const },
                  { label: 'Offers Accepted', value: stats.offersAccepted, tone: 'positive' as const },
                ].map((row) => (
                  <div key={row.label}>
                    <div className="jp-row-between" style={{ fontSize: 'var(--text-label)', marginBottom: 4 }}>
                      <span style={{ color: 'var(--text-secondary)' }}>{row.label}</span>
                      <span className="jp-tabular" style={{ fontWeight: 600 }}>{row.value}</span>
                    </div>
                    <ProgressBar
                      value={stats.totalSubmitted > 0 ? (row.value / stats.totalSubmitted) * 100 : 0}
                      tone={row.tone}
                    />
                  </div>
                ))}
                <p style={{ marginTop: 6, fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>
                  Offer acceptance rate (decided only): <span className="jp-tabular">{stats.offerAcceptanceRate}%</span>
                </p>
              </>
            ) : (
              <p style={{ fontSize: 'var(--text-support)', color: 'var(--text-muted)' }}>
                {summaryError ? 'Unavailable until summary metrics reload.' : 'No submitted applications yet.'}
              </p>
            )}
          </div>
        </div>

        <div>
          <div className="jp-section__head">
            <h3 className="jp-section__title">Upcoming Interviews</h3>
          </div>
          {interviewsLoading ? (
            <div className="jp-card jp-stack">
              <Skeleton width="60%" height={16} />
              <Skeleton width="85%" height={14} />
            </div>
          ) : interviews.length === 0 ? (
            <EmptyState title="No upcoming interviews" description="Your scheduled interviews will appear here." />
          ) : (
            <div className="jp-stack" style={{ gap: 10 }}>
              {interviews.map((round) => (
                <div key={round.id} className="jp-card" style={{ padding: '14px 16px' }}>
                  <div className="jp-row-between" style={{ alignItems: 'flex-start' }}>
                    <div>
                      <strong style={{ fontSize: 'var(--text-support)' }}>{round.title}</strong>
                      <p style={{ marginTop: 2, fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                        {round.companyName || 'Company'} · {formatDateTime(round.scheduledAt, round.timezone)}
                      </p>
                    </div>
                    <Badge tone="accent">{round.mode}</Badge>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      </section>

      {/* Recent Applications */}
      <section className="jp-section jp-reveal jp-stagger-4" aria-label="Recent applications">
        <div className="jp-section__head">
          <h3 className="jp-section__title">Recent Applications</h3>
        </div>
        {appsError ? (
          <ErrorState title="Could not load applications" description={appsError} onRetry={loadApps} />
        ) : appsLoading ? (
          <div className="jp-card jp-stack">
            <Skeleton width="100%" height={18} />
            <Skeleton width="90%" height={18} />
          </div>
        ) : apps.length === 0 ? (
          <EmptyState
            title="No tracked applications yet"
            description="Applications you explicitly create or mark as submitted will appear here with accurate historical match snapshots."
          />
        ) : (
          <div className="jp-table-wrap">
            <table className="jp-table">
              <thead>
                <tr>
                  <th>Company</th>
                  <th>Role</th>
                  <th>Location</th>
                  <th>Match</th>
                  <th>Status</th>
                  <th>Updated</th>
                </tr>
              </thead>
              <tbody>
                {apps.map((app) => (
                  <tr key={app.id}>
                    <td style={{ fontWeight: 500 }}>{app.snapshotCompanyName || '—'}</td>
                    <td style={{ color: 'var(--text-secondary)' }}>{app.snapshotJobTitle || '—'}</td>
                    <td style={{ color: 'var(--text-secondary)' }}>{app.snapshotLocation || '—'}</td>
                    <td className="jp-tabular" style={{ fontWeight: 600 }}>
                      {app.snapshotMatchScore != null ? `${app.snapshotMatchScore}%` : '—'}
                    </td>
                    <td>
                      <Badge tone={statusTone(app.status)} dot>
                        {app.status.replace(/_/g, ' ')}
                      </Badge>
                    </td>
                    <td style={{ color: 'var(--text-muted)' }}>
                      {formatDateTime(app.updatedAt)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  );
}
