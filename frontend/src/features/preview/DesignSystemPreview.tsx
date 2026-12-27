import { useState } from 'react';
import { Button } from '../../components/ui/Button';
import { ArrowUpRightIcon, MoreIcon, SearchIcon } from '../../components/ui/Icons';
import { MatchRing } from '../../components/ui/MatchRing';
import { Dropdown, Modal } from '../../components/ui/Overlays';
import {
  Badge,
  EmptyState,
  ErrorState,
  Pagination,
  ProgressBar,
  SegmentedControl,
  Skeleton,
  StatCard,
  ToggleSwitch,
  UploadZone,
} from '../../components/ui/Primitives';
import { TiltCard } from '../../components/ui/TiltCard';

/**
 * DEVELOPMENT-ONLY DESIGN SYSTEM PREVIEW.
 * All records below are clearly marked synthetic placeholder data used solely
 * to evaluate typography, spacing, motion, depth, and accessibility before
 * Task 1.17.2 integrates live backend APIs.
 */
const SYNTHETIC_APPS = [
  { id: '1', company: 'Razorpay', role: 'Java Backend Engineer (New Grad)', location: 'Bengaluru · Hybrid', score: 94, status: 'Shortlisted', tone: 'positive' as const, updated: '2h ago' },
  { id: '2', company: 'Groww', role: 'Software Development Engineer I', location: 'Bengaluru · Onsite', score: 88, status: 'Interview', tone: 'accent' as const, updated: '1d ago' },
  { id: '3', company: 'Postman', role: 'Backend Platform Intern', location: 'Hyderabad · Remote', score: 79, status: 'Under Review', tone: 'warning' as const, updated: '3d ago' },
  { id: '4', company: 'Zepto', role: 'Distributed Systems Engineer', location: 'Mumbai · Hybrid', score: 72, status: 'Submitted', tone: 'neutral' as const, updated: '5d ago' },
];

export function DesignSystemPreview({
  onNotify,
}: {
  onNotify: (text: string, tone?: 'default' | 'positive' | 'warning' | 'negative') => void;
}) {
  const [viewMode, setViewMode] = useState<'active' | 'all' | 'archived'>('active');
  const [immediateAlerts, setImmediateAlerts] = useState(true);
  const [quietHours, setQuietHours] = useState(true);
  const [modalOpen, setModalOpen] = useState(false);
  const [showSkeleton, setShowSkeleton] = useState(false);
  const [page, setPage] = useState(1);

  return (
    <div>
      {/* Hero Greeting */}
      <div className="jp-hero-row jp-reveal">
        <div>
          <div style={{ marginBottom: 12 }}>
            <Badge tone="accent" dot>Task 1.17.1 · Synthetic Design Preview</Badge>
          </div>
          <h2 className="jp-page-title">Good evening, Aarav.</h2>
          <p className="jp-page-subtitle">
            Three verified backend openings match your Java &amp; Spring Boot profile above 80%. Nothing is ever submitted without your explicit approval.
          </p>
        </div>
        <div className="jp-row">
          <Button variant="secondary" onClick={() => setShowSkeleton((v) => !v)}>
            {showSkeleton ? 'Show Live Cards' : 'Preview Skeleton'}
          </Button>
          <Button variant="primary" onClick={() => setModalOpen(true)}>
            Review Approval Modal
          </Button>
        </div>
      </div>

      {/* KPI Row */}
      <section aria-label="Career statistics" className="jp-grid-stats jp-reveal jp-stagger-1">
        <StatCard label="Submitted Applications" value="18" meta="+4 this week (synthetic)" positive />
        <StatCard label="Average Match Score" value="84.5%" meta="Across active Java roles" />
        <StatCard label="Upcoming Interviews" value="2" meta="Next: Thu, 11:00 AM IST" />
        <StatCard label="Offer Conversion" value="16.7%" meta="Undecided offers excluded" />
      </section>

      {/* Featured Recommendation (Selective 3D Tilt + Dimensional Match Ring) */}
      <section className="jp-section jp-reveal jp-stagger-2" aria-labelledby="rec-heading">
        <div className="jp-section__head">
          <h3 id="rec-heading" className="jp-section__title">Top Match Spotlight</h3>
          <SegmentedControl
            label="Filter recommendations"
            value={viewMode}
            onChange={setViewMode}
            options={[
              { value: 'active', label: 'Active' },
              { value: 'all', label: 'All' },
              { value: 'archived', label: 'Saved' },
            ]}
          />
        </div>

        <div className="jp-grid-2">
          {showSkeleton ? (
            <>
              <div className="jp-card jp-stack">
                <Skeleton width="45%" height={20} />
                <Skeleton width="70%" height={14} />
                <Skeleton width="100%" height={40} />
              </div>
              <div className="jp-card jp-stack">
                <Skeleton width="45%" height={20} />
                <Skeleton width="70%" height={14} />
                <Skeleton width="100%" height={40} />
              </div>
            </>
          ) : (
            <>
              <TiltCard elevated>
                <div className="jp-row-between" style={{ alignItems: 'flex-start' }}>
                  <div style={{ minWidth: 0 }}>
                    <div className="jp-row" style={{ marginBottom: 8 }}>
                      <Badge tone="positive" dot>High Confidence</Badge>
                      <Badge tone="neutral">Hyderabad · Hybrid</Badge>
                    </div>
                    <h4 style={{ fontSize: 'var(--text-card)', fontWeight: 600, letterSpacing: 'var(--tracking-snug)' }}>
                      Java Backend Developer (Fresher)
                    </h4>
                    <p style={{ marginTop: 4, fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
                      Acme Cloud Systems · Official Greenhouse Board
                    </p>
                  </div>
                  <MatchRing score={94} size={82} />
                </div>

                <div style={{ marginTop: 20 }}>
                  <div className="jp-row" style={{ gap: 6 }}>
                    <Badge tone="positive">Java 21</Badge>
                    <Badge tone="positive">Spring Boot</Badge>
                    <Badge tone="positive">PostgreSQL</Badge>
                    <Badge tone="positive">REST APIs</Badge>
                    <Badge tone="warning">Missing: Kubernetes</Badge>
                  </div>
                </div>

                <div style={{ marginTop: 20 }}>
                  <div className="jp-row-between" style={{ marginBottom: 6, fontSize: 'var(--text-label)', color: 'var(--text-secondary)' }}>
                    <span>Profile data completeness</span>
                    <span className="jp-tabular">92%</span>
                  </div>
                  <ProgressBar value={92} tone="positive" />
                </div>

                <div className="jp-row-between" style={{ marginTop: 22 }}>
                  <div className="jp-row">
                    <Button variant="primary" size="sm" onClick={() => setModalOpen(true)}>
                      Approve &amp; Open Link <ArrowUpRightIcon size={14} />
                    </Button>
                    <Button variant="secondary" size="sm" onClick={() => onNotify('Bookmarked synthetically.', 'positive')}>
                      Save Job
                    </Button>
                  </div>
                  <Dropdown
                    label="More actions"
                    trigger={
                      <Button variant="ghost" size="icon" aria-label="More job actions">
                        <MoreIcon size={16} />
                      </Button>
                    }
                    items={[
                      { id: 'explain', label: 'View Match Breakdown', onSelect: () => onNotify('Match breakdown modal connects in Task 1.17.2.') },
                      { id: 'skip', label: 'Skip Opportunity', danger: true, onSelect: () => onNotify('Opportunity skipped in preview.', 'warning') },
                    ]}
                  />
                </div>
              </TiltCard>

              <TiltCard>
                <div className="jp-stack" style={{ height: '100%', justifyContent: 'space-between' }}>
                  <div>
                    <div className="jp-row-between" style={{ marginBottom: 14 }}>
                      <span style={{ fontSize: 'var(--text-label)', fontWeight: 500, color: 'var(--text-secondary)' }}>
                        Upcoming Interview
                      </span>
                      <Badge tone="accent" dot>In 2 days</Badge>
                    </div>
                    <h4 style={{ fontSize: 'var(--text-card)', fontWeight: 600 }}>Technical Round 1 — System Basics</h4>
                    <p style={{ marginTop: 4, fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
                      Groww · Thu, 11:00 AM IST · 60 min video call
                    </p>
                  </div>

                  <div className="jp-card" style={{ padding: '14px 16px', background: 'rgba(255,255,255,0.03)' }}>
                    <div className="jp-stack" style={{ gap: 10 }}>
                      <ToggleSwitch
                        checked={immediateAlerts}
                        onChange={setImmediateAlerts}
                        label="Immediate Gmail match alerts (≥ 80%)"
                      />
                      <ToggleSwitch
                        checked={quietHours}
                        onChange={setQuietHours}
                        label="Quiet hours · 10:00 PM – 7:00 AM IST"
                      />
                    </div>
                  </div>

                  <div className="jp-row">
                    <Button variant="accent" size="sm" onClick={() => onNotify('Toast preview triggered.', 'positive')}>
                      Test Toast Feedback
                    </Button>
                    <Button variant="ghost" size="sm" onClick={() => onNotify('Error toast preview.', 'negative')}>
                      Test Error Toast
                    </Button>
                  </div>
                </div>
              </TiltCard>
            </>
          )}
        </div>
      </section>

      {/* Responsive Table */}
      <section className="jp-section jp-reveal jp-stagger-3" aria-labelledby="apps-heading">
        <div className="jp-section__head">
          <h3 id="apps-heading" className="jp-section__title">Recent Applications (Synthetic)</h3>
          <div className="jp-input-wrap" style={{ width: 240, maxWidth: '100%' }}>
            <span className="jp-input-icon"><SearchIcon size={14} /></span>
            <input className="jp-input jp-input--with-icon" placeholder="Filter by company…" aria-label="Filter applications" />
          </div>
        </div>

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
              {SYNTHETIC_APPS.map((row) => (
                <tr key={row.id}>
                  <td style={{ fontWeight: 500 }}>{row.company}</td>
                  <td style={{ color: 'var(--text-secondary)' }}>{row.role}</td>
                  <td style={{ color: 'var(--text-secondary)' }}>{row.location}</td>
                  <td className="jp-tabular" style={{ fontWeight: 600 }}>{row.score}%</td>
                  <td><Badge tone={row.tone} dot>{row.status}</Badge></td>
                  <td style={{ color: 'var(--text-muted)' }}>{row.updated}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <div style={{ marginTop: 16 }}>
          <Pagination page={page} totalPages={3} onChange={setPage} />
        </div>
      </section>

      {/* Inputs, Upload, Empty & Error States */}
      <section className="jp-section jp-reveal jp-stagger-4" aria-labelledby="states-heading">
        <div className="jp-section__head">
          <h3 id="states-heading" className="jp-section__title">System States &amp; Upload Foundation</h3>
        </div>
        <div className="jp-grid-3">
          <UploadZone label="Upload Resume (PDF or DOCX)" hint="Max 5 MB · Parsed safely on backend" />
          <EmptyState
            title="No skipped jobs yet"
            description="Opportunities you pass on appear here so you can revisit them anytime."
            actionLabel="Browse Discover"
            onAction={() => onNotify('Discover Jobs connects in Task 1.17.2.')}
          />
          <ErrorState
            title="Backend offline (preview)"
            description="Simulated error state showing clear recovery guidance without raw stack traces."
            onRetry={() => onNotify('Retry triggered in preview.', 'warning')}
          />
        </div>
      </section>

      {/* Human-in-the-Loop Modal */}
      <Modal
        open={modalOpen}
        onClose={() => setModalOpen(false)}
        title="Confirm Human-in-the-Loop Action"
        description="JobPilot AI never submits job applications automatically."
        footer={
          <>
            <Button variant="secondary" onClick={() => setModalOpen(false)}>Cancel</Button>
            <Button
              variant="accent"
              onClick={() => {
                setModalOpen(false);
                onNotify('Approved for manual submission (synthetic preview).', 'positive');
              }}
            >
              Approve &amp; Continue
            </Button>
          </>
        }
      >
        <div className="jp-stack">
          <p style={{ fontSize: 'var(--text-support)', color: 'var(--text-secondary)' }}>
            Approving this opening records your intent and opens the official company career link so you can submit manually.
          </p>
          <div className="jp-card" style={{ padding: 14, background: 'var(--bg-secondary)' }}>
            <div className="jp-row-between">
              <span style={{ fontWeight: 500, fontSize: 'var(--text-support)' }}>Java Backend Developer (Fresher)</span>
              <Badge tone="positive">94% Match</Badge>
            </div>
            <p style={{ marginTop: 4, fontSize: 'var(--text-label)', color: 'var(--text-muted)' }}>
              Acme Cloud Systems · Resume v2.pdf
            </p>
          </div>
        </div>
      </Modal>
    </div>
  );
}
