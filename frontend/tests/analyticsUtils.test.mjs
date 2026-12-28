import assert from 'node:assert/strict';
import test from 'node:test';
import {
  buildAnalyticsQueryString,
  buildRateCaption,
  computeCalendarIntensity,
  createStaleRequestGuard,
  formatDelta,
  formatPercent,
  formatScore,
  getSampleSizeWarning,
  humanizeLabel,
  normalizeSkillDisplay,
} from '../src/features/analytics/analyticsUtils.ts';

test('formatPercent handles zero denominators and unknown values without NaN or misleading 0%', () => {
  assert.equal(formatPercent(0, 0), '—');
  assert.equal(formatPercent(null, 10), '—');
  assert.equal(formatPercent(undefined, 10), '—');
  assert.equal(formatPercent(Number.NaN, 10), '—');
  assert.equal(formatPercent(Number.POSITIVE_INFINITY, 10), '—');
  assert.equal(formatPercent(0, 10), '0%');
  assert.equal(formatPercent(22.22, 18), '22.2%');
  assert.equal(formatPercent(30, 100), '30%');
});

test('formatScore preserves valid 0% score and hides unknown/zero samples', () => {
  assert.equal(formatScore(0, 1), '0.0%');
  assert.equal(formatScore(0, 0), '—');
  assert.equal(formatScore(null, 0), '—');
  assert.equal(formatScore(78.45, 5), '78.5%');
});

test('formatDelta distinguishes unavailable comparison data from real changes', () => {
  assert.deepEqual(formatDelta(null, 'PERCENT', false, null), {
    text: 'Insufficient comparison data',
    tone: 'neutral',
  });
  assert.deepEqual(formatDelta(12.5, 'PERCENTAGE_POINTS', true, null), {
    text: '+12.5 pp vs prev',
    tone: 'positive',
  });
  assert.deepEqual(formatDelta(-5, 'SCORE', true, null), {
    text: '-5.0 pts vs prev',
    tone: 'negative',
  });
  assert.deepEqual(formatDelta(0, 'PERCENT', true, null), {
    text: '0.0% vs prev',
    tone: 'neutral',
  });
});

test('buildRateCaption explains numerators, denominators, and zero-submission states', () => {
  assert.equal(buildRateCaption(4, 18), '4 of 18 submitted');
  assert.equal(buildRateCaption(0, 0), 'Insufficient data (0 submitted)');
  assert.equal(buildRateCaption(null, 10), '');
});

test('getSampleSizeWarning warns for small resume samples under threshold', () => {
  assert.equal(getSampleSizeWarning(0), null);
  assert.match(getSampleSizeWarning(1) ?? '', /Only 1 application used this resume/);
  assert.match(getSampleSizeWarning(3) ?? '', /Only 3 applications used this resume/);
  assert.equal(getSampleSizeWarning(5), null);
  assert.equal(getSampleSizeWarning(20), null);
});

test('normalizeSkillDisplay prevents Java and JavaScript collisions', () => {
  assert.equal(normalizeSkillDisplay('java'), 'Java');
  assert.equal(normalizeSkillDisplay('Core Java'), 'Java');
  assert.equal(normalizeSkillDisplay('javascript'), 'JavaScript');
  assert.equal(normalizeSkillDisplay('js'), 'JavaScript');
  assert.equal(normalizeSkillDisplay('spring-boot'), 'Spring Boot');
  assert.equal(normalizeSkillDisplay('reactjs'), 'React');
  assert.equal(normalizeSkillDisplay('postgres'), 'PostgreSQL');
});

test('computeCalendarIntensity buckets submission activity accurately', () => {
  assert.equal(computeCalendarIntensity(0, 10), 0);
  assert.equal(computeCalendarIntensity(2, 10), 1);
  assert.equal(computeCalendarIntensity(5, 10), 2);
  assert.equal(computeCalendarIntensity(7, 10), 3);
  assert.equal(computeCalendarIntensity(10, 10), 4);
});

test('createStaleRequestGuard prevents late responses from overwriting newer state or switched user', () => {
  const guard = createStaleRequestGuard();
  const req1 = guard.next();
  const req2 = guard.next();
  assert.equal(guard.isLatest(req1), false);
  assert.equal(guard.isLatest(req2), true);
  guard.invalidate();
  assert.equal(guard.isLatest(req2), false);
});

test('buildAnalyticsQueryString omits empty filters and includes custom dates only when custom', () => {
  assert.equal(
    buildAnalyticsQueryString({ range: '30d', from: '2026-01-01', to: '2026-01-31', company: 'Acme', role: '' }),
    'range=30d&company=Acme'
  );
  assert.equal(
    buildAnalyticsQueryString(
      { range: 'custom', from: '2026-10-01', to: '2026-10-31', workMode: 'REMOTE' },
      { granularity: 'WEEKLY' }
    ),
    'range=custom&from=2026-10-01&to=2026-10-31&workMode=REMOTE&granularity=WEEKLY'
  );
  assert.equal(humanizeLabel('OFFER_ACCEPTED'), 'Offer Accepted');
});
