import assert from 'node:assert/strict';
import test from 'node:test';
import {
  buildCompanyQueryString,
  companyProfileId,
  formatBestMatchScore,
  getCompanyInitials,
  isSafeExternalUrl,
} from '../src/features/companies/companyUtils.ts';

test('company profile routes accept only a single UUID segment', () => {
  const id = '00000000-1234-4321-aaaa-0123456789ab';
  assert.equal(companyProfileId('/companies/' + id), id);
  assert.equal(companyProfileId('/companies/' + id + '/'), id);
  for (const path of ['/companies', '/companies/invalid', '/companies/' + id + '/other', '/jobs/' + id]) {
    assert.equal(companyProfileId(path), null);
  }
});

test('getCompanyInitials handles single-word, multi-word, and empty names', () => {
  assert.equal(getCompanyInitials('Razorpay'), 'RA');
  assert.equal(getCompanyInitials('Google Cloud'), 'GC');
  assert.equal(getCompanyInitials(''), 'CO');
  assert.equal(getCompanyInitials(null), 'CO');
});

test('formatBestMatchScore distinguishes unanalyzed from valid 0% match score', () => {
  assert.equal(formatBestMatchScore(null, 0), 'Not analyzed');
  assert.equal(formatBestMatchScore(0, 0), 'Not analyzed');
  assert.equal(formatBestMatchScore(0, 1), '0%');
  assert.equal(formatBestMatchScore(86.4, 3), '86.4%');
  assert.equal(formatBestMatchScore(86, 3), '86%');
});

test('isSafeExternalUrl allows only http/https schemes', () => {
  assert.equal(isSafeExternalUrl('https://careers.example.com'), true);
  assert.equal(isSafeExternalUrl('http://example.com'), true);
  assert.equal(isSafeExternalUrl('javascript:alert(1)'), false);
  assert.equal(isSafeExternalUrl('data:text/html,hi'), false);
  assert.equal(isSafeExternalUrl(null), false);
});

test('buildCompanyQueryString serializes only active filters', () => {
  assert.equal(
    buildCompanyQueryString({
      q: 'Acme',
      industry: 'PRODUCT_TECH',
      location: 'Hyderabad',
      fresherOnly: true,
      hasOpenings: true,
      hasQualifiedMatches: false,
      sortBy: 'best_match',
      page: 1,
      size: 12,
    }),
    'q=Acme&industry=PRODUCT_TECH&location=Hyderabad&fresherOnly=true&hasOpenings=true&sortBy=best_match&page=1&size=12'
  );
});
