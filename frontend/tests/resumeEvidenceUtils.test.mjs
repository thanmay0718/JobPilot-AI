import assert from 'node:assert/strict';
import test from 'node:test';
import {
  analyzeBulletStatements,
  compareProfileResumeAndJobSkills,
  compareVersionScores,
  normalizeCanonicalSkill,
  textContainsSkillEvidence,
} from '../src/features/resumes/resumeEvidenceUtils.ts';

test('normalizeCanonicalSkill handles controlled aliases accurately', () => {
  assert.equal(normalizeCanonicalSkill('ReactJS'), 'React');
  assert.equal(normalizeCanonicalSkill('NodeJS'), 'Node.js');
  assert.equal(normalizeCanonicalSkill('Postgres'), 'PostgreSQL');
  assert.equal(normalizeCanonicalSkill('SpringBoot'), 'Spring Boot');
  assert.equal(normalizeCanonicalSkill('K8s'), 'Kubernetes');
});

test('textContainsSkillEvidence prevents false positives across similar tokens', () => {
  // Java vs JavaScript
  assert.equal(textContainsSkillEvidence('Built frontend with JavaScript and TypeScript', 'Java'), false);
  assert.equal(textContainsSkillEvidence('Built backend APIs in Java 21', 'Java'), true);

  // C vs words containing c vs C++ vs C#
  assert.equal(textContainsSkillEvidence('Created clean code for cloud services', 'C'), false);
  assert.equal(textContainsSkillEvidence('Implemented parser in C and Python', 'C'), true);
  assert.equal(textContainsSkillEvidence('Systems programming in C++', 'C'), false);
  assert.equal(textContainsSkillEvidence('Backend service in C#', 'C++'), false);
  assert.equal(textContainsSkillEvidence('Backend service in C#', 'C#'), true);

  // SQL vs PostgreSQL
  assert.equal(textContainsSkillEvidence('Used PostgreSQL for persistence', 'SQL'), false);
  assert.equal(textContainsSkillEvidence('Wrote complex SQL queries', 'SQL'), true);

  // React vs React Native
  assert.equal(textContainsSkillEvidence('Mobile app in React Native', 'React'), false);
  assert.equal(textContainsSkillEvidence('Web app in ReactJS', 'React'), true);

  // Spring vs Spring Boot
  assert.equal(textContainsSkillEvidence('REST API with Spring Boot', 'Spring'), false);
  assert.equal(textContainsSkillEvidence('Legacy Spring MVC app', 'Spring'), true);

  // Go vs English verb "go"
  assert.equal(textContainsSkillEvidence('Users can go to the checkout page', 'Go'), false);
  assert.equal(textContainsSkillEvidence('Microservice built in Go and Docker', 'Go'), true);
});

test('compareProfileResumeAndJobSkills separates listed-only vs project evidence', () => {
  const parsed = {
    resumeId: 'r1',
    parseStatus: 'PARSED',
    parserVersion: '1.0',
    detectedFormat: 'PDF',
    overallConfidence: 'HIGH',
    warnings: [],
    parsedData: {
      skills: [{ name: 'Java' }, { name: 'Spring Boot' }, { name: 'PostgreSQL' }],
      projects: [
        {
          title: 'Order API',
          summary: 'Developed REST APIs using Spring Boot and PostgreSQL.',
          techStack: ['Spring Boot', 'PostgreSQL'],
        },
      ],
      experiences: [],
      educations: [],
    },
  };

  const result = compareProfileResumeAndJobSkills(
    ['Java', 'Docker'],
    parsed,
    ['Java', 'Docker'],
    ['Redis']
  );

  const byKey = new Map(result.map((e) => [e.key, e]));
  assert.equal(byKey.get('java')?.inProfile, true);
  assert.equal(byKey.get('java')?.inResume, true);
  assert.deepEqual(byKey.get('java')?.evidenceLevels, ['LISTED_ONLY']);
  assert.deepEqual(byKey.get('spring boot')?.evidenceLevels, ['PROJECT_EVIDENCE']);
  assert.equal(byKey.get('docker')?.inProfile, true);
  assert.equal(byKey.get('docker')?.inResume, false);
  assert.equal(byKey.get('docker')?.jobRequirement, 'REQUIRED');
  assert.equal(byKey.get('redis')?.jobRequirement, 'PREFERRED');
});

test('analyzeBulletStatements flags generic descriptions without fabricating metrics', () => {
  const parsed = {
    resumeId: 'r1',
    parseStatus: 'PARSED',
    parserVersion: '1.0',
    detectedFormat: 'PDF',
    overallConfidence: 'HIGH',
    warnings: [],
    parsedData: {
      skills: [],
      projects: [{ title: 'Shop', summary: 'Worked on an e-commerce application.', techStack: [] }],
      experiences: [],
      educations: [],
    },
  };

  const findings = analyzeBulletStatements(parsed);
  assert.equal(findings.length, 1);
  assert.equal(findings[0]?.issue, 'Generic opening phrase');
  assert.equal(/40%|10,000|revenue/i.test(findings[0]?.suggestedStructure ?? ''), false);
});

test('compareVersionScores computes percentage-point deltas only for compatible same-job results', () => {
  assert.deepEqual(compareVersionScores(72, 'v1', 84, 'v1', true), {
    compatible: true,
    deltaPercentagePoints: 12,
    note: '+12.0 percentage points',
  });
  assert.equal(compareVersionScores(72, 'v1', 84, 'v1', false).compatible, false);
  assert.equal(compareVersionScores(72, 'v1', 84, 'v2', true).compatible, false);
  assert.equal(compareVersionScores(null, 'v1', 84, 'v1', true).compatible, false);
});
