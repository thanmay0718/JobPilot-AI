import assert from 'node:assert/strict';
import test from 'node:test';
import {
  applyDayPreset,
  formatScheduleSummary,
  formatTime12h,
  isTimeInQuietHours,
  validateScheduleSlots,
} from '../src/features/notifications/scheduleUtils.ts';

test('applyDayPreset returns expected day sets', () => {
  assert.equal(applyDayPreset('EVERY_DAY').length, 7);
  assert.deepEqual(applyDayPreset('WEEKDAYS'), ['MON', 'TUE', 'WED', 'THU', 'FRI']);
  assert.deepEqual(applyDayPreset('WEEKENDS'), ['SAT', 'SUN']);
  assert.deepEqual(applyDayPreset('MWF'), ['MON', 'WED', 'FRI']);
});

test('validateScheduleSlots prevents empty custom days, duplicates, and >2 slots', () => {
  assert.equal(validateScheduleSlots('EMAIL_DISABLED', [], []).valid, true);
  assert.equal(validateScheduleSlots('CUSTOM_SCHEDULE', [], ['09:00']).valid, false);
  assert.equal(validateScheduleSlots('DAILY_DIGEST', ['MON'], ['09:00', '09:00']).valid, false);
  assert.equal(validateScheduleSlots('DAILY_DIGEST', ['MON'], ['08:00', '12:00', '18:00']).valid, false);

  const ok = validateScheduleSlots('CUSTOM_SCHEDULE', ['MON', 'WED', 'FRI'], ['08:30', '18:00'], '22:00', '08:00');
  assert.equal(ok.valid, true);
  assert.equal(ok.quietHoursConflict, false);

  const conflict = validateScheduleSlots('DAILY_DIGEST', ['MON'], ['23:00'], '22:00', '08:00');
  assert.equal(conflict.valid, true);
  assert.equal(conflict.quietHoursConflict, true);
});

test('isTimeInQuietHours handles overnight and same-day windows', () => {
  assert.equal(isTimeInQuietHours('23:30', '22:00', '08:00'), true);
  assert.equal(isTimeInQuietHours('07:59', '22:00', '08:00'), true);
  assert.equal(isTimeInQuietHours('08:00', '22:00', '08:00'), false);
  assert.equal(isTimeInQuietHours('14:00', '13:00', '15:00'), true);
  assert.equal(isTimeInQuietHours('15:00', '13:00', '15:00'), false);
});

test('formatTime12h and formatScheduleSummary format cleanly', () => {
  assert.equal(formatTime12h('00:30'), '12:30 AM');
  assert.equal(formatTime12h('09:00'), '9:00 AM');
  assert.equal(formatTime12h('18:30'), '6:30 PM');
  assert.match(formatScheduleSummary('DAILY_DIGEST', [], ['09:00'], 'Asia/Kolkata'), /9:00 AM IST/);
  assert.match(formatScheduleSummary('HYBRID', ['MON', 'TUE', 'WED', 'THU', 'FRI'], ['08:30'], 'Asia/Kolkata'), /Weekdays at 8:30 AM IST/);
  assert.match(formatScheduleSummary('EMAIL_DISABLED', [], [], 'Asia/Kolkata'), /paused/i);
});
