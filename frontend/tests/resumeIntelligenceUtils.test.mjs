import assert from 'node:assert/strict';
import test from 'node:test';
import {
  buildImprovementSuggestions,
  compareParsedResumes,
  evaluateAtsReadability,
  evaluateResumeHealth,
} from '../src/features/resumes/resumeIntelligenceUtils.ts';

test('resume health does not penalize fresh graduates with strong projects', () => {
  const fresherParsed = {
    resumeId: 'r1',
    parseStatus: 'PARSED',
    parsedAt: '2026-12-28T10:00:00Z',
    parserVersion: '1.0.0',
    detectedFormat: 'PDF',
    overallConfidence: 'HIGH',
    warnings: [],
    errorCode: null,
    errorSummary: null,
    parsedData: {
      skills: ['Java', 'Spring Boot', 'PostgreSQL', 'React', 'TypeScript', 'Git', 'Docker', 'REST'].map((n) => ({
        name: n, normalizedName: n, confidence: 'HIGH', status: 'EXTRACTED',
      })),
      educations: [{ institution: 'IIT', degree: 'B.Tech', fieldOfStudy: 'CS', startDate: null, endDate: '2026', isCurrent: false, gradeText: null, confidence: 'HIGH', missingFields: [] }],
      experiences: [],
      totalExperienceMonths: null,
      experienceDurationStatus: 'UNKNOWN',
      projects: [
        { title: 'JobPilot AI', summary: 'Full stack platform', techStack: ['Java', 'React'], startDate: null, endDate: null, confidence: 'HIGH', missingFields: [] },
        { title: 'Distributed Cache', summary: 'LRU store', techStack: ['Java'], startDate: null, endDate: null, confidence: 'HIGH', missingFields: [] },
      ],
    },
  };
  const report = evaluateResumeHealth(fresherParsed);
  assert.ok(report.overallScore !== null && report.overallScore >= 90);
});

test('missing or unparsed resume returns null health score and actionable suggestion', () => {
  const report = evaluateResumeHealth(null);
  assert.equal(report.overallScore, null);
  assert.equal(evaluateAtsReadability(null)[0].status, 'UNAVAILABLE');
  assert.equal(buildImprovementSuggestions(null)[0].priority, 'HIGH');
});

test('compares two parsed resumes accurately showing added/removed skills and deltas', () => {
  const a = {
    resumeId: 'a', parseStatus: 'PARSED', parsedAt: null, parserVersion: '1.0.0', detectedFormat: 'PDF',
    overallConfidence: 'MEDIUM', warnings: [], errorCode: null, errorSummary: null,
    parsedData: {
      skills: [{ name: 'Java', normalizedName: 'Java', confidence: 'HIGH', status: 'EXTRACTED' }],
      educations: [], experiences: [], totalExperienceMonths: null, experienceDurationStatus: 'UNKNOWN', projects: [],
    },
  };
  const b = {
    resumeId: 'b', parseStatus: 'PARSED', parsedAt: null, parserVersion: '1.0.0', detectedFormat: 'DOCX',
    overallConfidence: 'HIGH', warnings: [], errorCode: null, errorSummary: null,
    parsedData: {
      skills: [
        { name: 'Java', normalizedName: 'Java', confidence: 'HIGH', status: 'EXTRACTED' },
        { name: 'Spring Boot', normalizedName: 'Spring Boot', confidence: 'HIGH', status: 'EXTRACTED' },
      ],
      educations: [{ institution: 'VIT', degree: 'B.Tech', fieldOfStudy: 'CSE', startDate: null, endDate: null, isCurrent: false, gradeText: null, confidence: 'HIGH', missingFields: [] }],
      experiences: [], totalExperienceMonths: null, experienceDurationStatus: 'UNKNOWN', projects: [],
    },
  };
  const diff = compareParsedResumes(a, b);
  assert.deepEqual(diff.sharedSkills, ['Java']);
  assert.deepEqual(diff.addedSkills, ['Spring Boot']);
  assert.deepEqual(diff.removedSkills, []);
  assert.equal(diff.educationDelta, 1);
});
