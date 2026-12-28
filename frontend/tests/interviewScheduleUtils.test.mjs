import assert from 'node:assert/strict';
import test from 'node:test';
import {
  classifyRoundTiming,
  detectScheduleConflicts,
  formatDateKeyInTimezone,
  isoToDateTimeLocalInput,
  resolveZonedDateTimeInput,
  zonedDateTimeInputToUtcIso,
} from '../src/features/interviews/interviewScheduleUtils.ts';

test('classifies upcoming, starting soon, in progress, past, completed, cancelled, and awaiting schedule accurately', () => {
  const now = Date.parse('2026-12-28T10:00:00Z');
  assert.equal(classifyRoundTiming({ status: 'SCHEDULED', scheduledAt: '2026-12-27T10:00:00Z', durationMinutes: 60 }, now).timing, 'PAST_AWAITING_UPDATE');
  assert.equal(classifyRoundTiming({ status: 'SCHEDULED', scheduledAt: '2026-12-28T09:55:00Z', durationMinutes: null }, now).timing, 'PAST_AWAITING_UPDATE');
  assert.equal(classifyRoundTiming({ status: 'SCHEDULED', scheduledAt: '2026-12-28T09:45:00Z', durationMinutes: 60 }, now).timing, 'IN_PROGRESS');
  assert.equal(classifyRoundTiming({ status: 'RESCHEDULED', scheduledAt: '2026-12-28T10:15:00Z', durationMinutes: 45 }, now).timing, 'STARTING_SOON');
  assert.equal(classifyRoundTiming({ status: 'SCHEDULED', scheduledAt: '2026-12-29T10:00:00Z', durationMinutes: 60 }, now).timing, 'UPCOMING');
  assert.equal(classifyRoundTiming({ status: 'CANCELLED', scheduledAt: '2026-12-29T10:00:00Z', durationMinutes: 60 }, now).isUpcomingOrActive, false);
  assert.equal(classifyRoundTiming({ status: 'COMPLETED', scheduledAt: '2026-12-27T10:00:00Z', durationMinutes: 60 }, now).isUpcomingOrActive, false);

  const unscheduled = classifyRoundTiming({ status: 'SCHEDULED', scheduledAt: null, durationMinutes: null }, now);
  assert.equal(unscheduled.timing, 'UNSCHEDULED');
  assert.equal(unscheduled.label, 'Awaiting schedule');
  assert.equal(unscheduled.isUpcomingOrActive, false);
});

test('detects overlapping intervals, allows back-to-back, ignores cancelled and self, never fabricates duration', () => {
  const rounds = [
    { id: 'r1', status: 'SCHEDULED', scheduledAt: '2026-12-29T10:00:00Z', durationMinutes: 60 },
    { id: 'r2', status: 'CANCELLED', scheduledAt: '2026-12-29T11:00:00Z', durationMinutes: 60 },
    { id: 'r3', status: 'SCHEDULED', scheduledAt: '2026-12-29T12:00:00Z', durationMinutes: null },
  ];
  assert.equal(detectScheduleConflicts(rounds, Date.parse('2026-12-29T10:30:00Z'), 60).length, 1);
  assert.equal(detectScheduleConflicts(rounds, Date.parse('2026-12-29T11:00:00Z'), 60).length, 0);
  assert.equal(detectScheduleConflicts(rounds, Date.parse('2026-12-29T10:30:00Z'), 60, 'r1').length, 0);
  assert.equal(detectScheduleConflicts(rounds, Date.parse('2026-12-29T12:15:00Z'), 30).length, 0);
});

test('resolves DST transitions accurately and rejects nonexistent gap times in America/New_York', () => {
  // Spring-forward day: 2026-03-08 03:30 EDT = 07:30Z
  const springUtc = zonedDateTimeInputToUtcIso('2026-03-08T03:30', 'America/New_York');
  assert.equal(springUtc, '2026-03-08T07:30:00.000Z');
  assert.equal(isoToDateTimeLocalInput(springUtc, 'America/New_York'), '2026-03-08T03:30');

  // Nonexistent spring-forward gap time must return null
  assert.equal(zonedDateTimeInputToUtcIso('2026-03-08T02:30', 'America/New_York'), null);

  // Fall-back day: 2026-11-01 03:30 EST = 08:30Z
  const fallUtc = zonedDateTimeInputToUtcIso('2026-11-01T03:30', 'America/New_York');
  assert.equal(fallUtc, '2026-11-01T08:30:00.000Z');
  assert.equal(isoToDateTimeLocalInput(fallUtc, 'America/New_York'), '2026-11-01T03:30');

  // Invalid timezone rejected instead of silently falling back
  assert.equal(zonedDateTimeInputToUtcIso('2026-12-28T10:00', 'Invalid/Zone'), null);
  assert.equal(resolveZonedDateTimeInput('2026-12-28T10:00', 'Invalid/Zone').status, 'INVALID_TIMEZONE');

  // Ambiguous DST fall-back overlap: 2026-11-01 01:30 America/New_York occurs TWICE
  const ambiguous = resolveZonedDateTimeInput('2026-11-01T01:30', 'America/New_York');
  assert.equal(ambiguous.status, 'AMBIGUOUS');
  assert.equal(ambiguous.utcIso, null);
  assert.deepEqual(
    ambiguous.candidates.map((c) => c.utcIso),
    ['2026-11-01T05:30:00.000Z', '2026-11-01T06:30:00.000Z']
  );
  // Nonexistent gap reports NONEXISTENT status
  assert.equal(resolveZonedDateTimeInput('2026-03-08T02:30', 'America/New_York').status, 'NONEXISTENT');
});

test('formats calendar date keys across Asia/Kolkata, UTC, and leap years', () => {
  const utcEvening = new Date('2026-12-28T20:00:00Z');
  assert.equal(formatDateKeyInTimezone(utcEvening, 'UTC'), '2026-12-28');
  assert.equal(formatDateKeyInTimezone(utcEvening, 'Asia/Kolkata'), '2026-12-29');
  assert.equal(formatDateKeyInTimezone(new Date('2024-02-29T12:00:00Z'), 'UTC'), '2024-02-29');
});
