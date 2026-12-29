import assert from 'node:assert/strict';
import test from 'node:test';
import {
  classifyNotificationPriority,
  clusterNotificationsInBucket,
  describeQuietHours,
  getTimeBucket,
  groupNotificationsByTime,
  isSafeHttpUrl,
} from '../src/features/notifications/notificationUtils.ts';

test('classifyNotificationPriority maps bands accurately and handles unknown scores', () => {
  assert.equal(classifyNotificationPriority(95).band, 'EXCEPTIONAL');
  assert.equal(classifyNotificationPriority(84.5).band, 'STRONG');
  assert.equal(classifyNotificationPriority(76).band, 'GOOD');
  assert.equal(classifyNotificationPriority(60).band, 'STANDARD');
  assert.equal(classifyNotificationPriority(null).label, 'Update');
});

test('groupNotificationsByTime buckets Today, Yesterday, Earlier This Week, and Older Updates', () => {
  const now = new Date('2026-12-29T12:00:00Z');
  const items = [
    { id: '1', title: 'Today job', body: '', read: false, createdAt: '2026-12-29T08:00:00Z' },
    { id: '2', title: 'Yesterday job', body: '', read: true, createdAt: '2026-12-28T10:00:00Z' },
    { id: '3', title: 'This week job', body: '', read: false, createdAt: '2026-12-25T10:00:00Z' },
    { id: '4', title: 'Old job', body: '', read: true, createdAt: '2026-11-01T10:00:00Z' },
  ];

  assert.equal(getTimeBucket(items[0].createdAt, now), 'Today');
  assert.equal(getTimeBucket(items[1].createdAt, now), 'Yesterday');
  assert.equal(getTimeBucket(items[2].createdAt, now), 'Earlier This Week');
  assert.equal(getTimeBucket(items[3].createdAt, now), 'Older Updates');

  const groups = groupNotificationsByTime(items, now);
  assert.equal(groups.length, 4);
  assert.equal(groups[0].bucket, 'Today');
  assert.equal(groups[0].unreadCount, 1);
  assert.equal(groups[1].unreadCount, 0);
});

test('isSafeHttpUrl rejects non-http protocols', () => {
  assert.equal(isSafeHttpUrl('https://jobs.example.com/1'), true);
  assert.equal(isSafeHttpUrl('http://jobs.example.com/2'), true);
  assert.equal(isSafeHttpUrl('javascript:alert(1)'), false);
  assert.equal(isSafeHttpUrl('data:text/html,hi'), false);
  assert.equal(isSafeHttpUrl(null), false);
});

test('describeQuietHours explains overnight and same-day windows clearly', () => {
  assert.match(describeQuietHours(null, null), /off/i);
  assert.match(describeQuietHours('22:00:00', '07:00:00'), /Overnight/i);
  assert.match(describeQuietHours('13:00:00', '15:00:00'), /Daily/i);
  assert.match(describeQuietHours('09:00', '09:00'), /inactive/i);
});

test('clusterNotificationsInBucket groups multiple same-company job alerts and isolates security events', () => {
  const items = [
    {
      id: 'j1',
      notificationType: 'JOB_MATCH_ALERT',
      title: 'Backend Engineer',
      body: '',
      read: false,
      createdAt: '2026-12-29T10:00:00Z',
      payload: { companyName: 'Glean', jobTitle: 'Backend Engineer', matchScore: 91 },
    },
    {
      id: 'j2',
      notificationType: 'JOB_MATCH_ALERT',
      title: 'Platform Engineer',
      body: '',
      read: true,
      createdAt: '2026-12-29T09:00:00Z',
      payload: { companyName: 'Glean', jobTitle: 'Platform Engineer', matchScore: 84 },
    },
    {
      id: 's1',
      notificationType: 'SYSTEM_ALERT',
      title: 'Security alert',
      body: 'New sign-in detected',
      read: false,
      createdAt: '2026-12-29T08:00:00Z',
      payload: null,
    },
  ];

  const clusters = clusterNotificationsInBucket(items);
  assert.equal(clusters.length, 2);
  const glean = clusters.find((c) => c.companyName === 'Glean');
  assert.ok(glean);
  assert.equal(glean.isCluster, true);
  assert.equal(glean.label, '2 opportunities at Glean');
  assert.equal(glean.unreadCount, 1);
  assert.equal(glean.highestScore, 91);

  const security = clusters.find((c) => c.key === 'single-s1');
  assert.ok(security);
  assert.equal(security.isCluster, false);
});
