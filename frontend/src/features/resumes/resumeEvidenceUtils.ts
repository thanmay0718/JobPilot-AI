import type { ResumeParseResponse } from '../../api/models';

/**
 * Pure, deterministic utilities for Advanced Resume Intelligence:
 * - Controlled skill alias normalization with strict false-positive guards
 * - Contextual skill evidence detection across parsed sections
 * - Profile vs Resume vs Job skill comparison
 * - Bullet-level evidence-safe Resume Improvement Coach
 * - Prioritized Improvement Plan & Job-Specific Version Comparison
 *
 * Never fabricates achievements, metrics, proficiency, or years of experience.
 */

const SKILL_ALIAS_MAP: Record<string, string> = {
  java: 'Java',
  'core java': 'Java',
  'java 17': 'Java',
  'java 21': 'Java',
  javascript: 'JavaScript',
  js: 'JavaScript',
  ecmascript: 'JavaScript',
  typescript: 'TypeScript',
  ts: 'TypeScript',
  react: 'React',
  reactjs: 'React',
  'react.js': 'React',
  'react native': 'React Native',
  node: 'Node.js',
  nodejs: 'Node.js',
  'node.js': 'Node.js',
  spring: 'Spring',
  springboot: 'Spring Boot',
  'spring-boot': 'Spring Boot',
  'spring boot': 'Spring Boot',
  sql: 'SQL',
  postgres: 'PostgreSQL',
  postgresql: 'PostgreSQL',
  mysql: 'MySQL',
  mongodb: 'MongoDB',
  redis: 'Redis',
  kafka: 'Kafka',
  docker: 'Docker',
  k8s: 'Kubernetes',
  kubernetes: 'Kubernetes',
  python: 'Python',
  aws: 'AWS',
  gcp: 'GCP',
  git: 'Git',
  'c++': 'C++',
  'c#': 'C#',
  c: 'C',
  go: 'Go',
  golang: 'Go',
};

export function normalizeCanonicalSkill(raw: string): string {
  const cleaned = raw.trim().replace(/\s+/g, ' ');
  if (!cleaned) return '';
  return SKILL_ALIAS_MAP[cleaned.toLowerCase()] ?? cleaned;
}

function escapeRegex(s: string): string {
  return s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

/**
 * Checks whether a canonical skill appears inside text with strict token boundaries
 * to prevent false positives:
 * - Java vs JavaScript
 * - C vs C++ vs C# vs arbitrary words containing 'c'
 * - SQL vs PostgreSQL
 * - React vs React Native
 * - Spring vs Spring Boot
 * - Go vs ordinary lowercase English verb "go"
 */
export function textContainsSkillEvidence(text: string, skillName: string): boolean {
  if (!text || !skillName) return false;
  const canonical = normalizeCanonicalSkill(skillName);
  const lowerCanonical = canonical.toLowerCase();

  // Case-sensitive guard for ambiguous English verb "go" vs language "Go"/"Golang"
  if (lowerCanonical === 'go') {
    return /\b(?:Go|Golang|golang)\b/.test(text);
  }

  // Exact boundary handling for C / C++ / C#
  if (lowerCanonical === 'c') {
    return /(^|[^A-Za-z0-9_+#])C([^A-Za-z0-9_+#]|$)/.test(text);
  }
  if (lowerCanonical === 'c++') {
    return /(^|[^A-Za-z0-9_])C\+\+([^A-Za-z0-9_]|$)/i.test(text);
  }
  if (lowerCanonical === 'c#') {
    return /(^|[^A-Za-z0-9_])C#([^A-Za-z0-9_]|$)/i.test(text);
  }

  // Build candidate spellings for the canonical skill
  const spellings = new Set<string>([canonical]);
  for (const [alias, target] of Object.entries(SKILL_ALIAS_MAP)) {
    if (target.toLowerCase() === lowerCanonical) {
      spellings.add(alias);
    }
  }

  for (const spelling of spellings) {
    // Prevent "Java" matching "JavaScript", "Spring" matching "Spring Boot",
    // "React" matching "React Native", "SQL" matching "PostgreSQL"/"MySQL".
    const escaped = escapeRegex(spelling);
    let pattern: RegExp;
    if (lowerCanonical === 'java') {
      pattern = new RegExp(`(^|[^A-Za-z0-9_])java(?![A-Za-z0-9_]*script)([^A-Za-z0-9_]|$)`, 'i');
    } else if (lowerCanonical === 'react') {
      pattern = new RegExp(`(^|[^A-Za-z0-9_])(?:react(?:\\.?js)?)(?!\\s+native)([^A-Za-z0-9_]|$)`, 'i');
    } else if (lowerCanonical === 'spring') {
      pattern = new RegExp(`(^|[^A-Za-z0-9_])spring(?!\\s*-?\\s*boot)([^A-Za-z0-9_]|$)`, 'i');
    } else if (lowerCanonical === 'sql') {
      pattern = new RegExp(`(?<!postgre|my|no|ms|pl/)\\b${escaped}\\b`, 'i');
    } else {
      pattern = new RegExp(`(^|[^A-Za-z0-9_])${escaped}([^A-Za-z0-9_]|$)`, 'i');
    }
    if (pattern.test(text)) {
      return true;
    }
  }
  return false;
}

export type SkillEvidenceLevel =
  | 'PROJECT_EVIDENCE'
  | 'EXPERIENCE_EVIDENCE'
  | 'EDUCATION_EVIDENCE'
  | 'LISTED_ONLY'
  | 'NOT_DETECTED';

export interface SkillComparisonEntry {
  key: string;
  skillName: string;
  inProfile: boolean;
  inResume: boolean;
  evidenceLevels: SkillEvidenceLevel[];
  excerpts: string[];
  jobRequirement: 'REQUIRED' | 'PREFERRED' | 'NONE';
}

function shortenExcerpt(text: string, max = 140): string {
  const cleaned = text.trim().replace(/\s+/g, ' ');
  return cleaned.length <= max ? cleaned : `${cleaned.slice(0, max - 1)}…`;
}

export function compareProfileResumeAndJobSkills(
  profileSkills: string[],
  parsed: ResumeParseResponse | null | undefined,
  jobRequiredSkills: string[] = [],
  jobPreferredSkills: string[] = []
): SkillComparisonEntry[] {
  const map = new Map<string, SkillComparisonEntry>();

  const ensure = (raw: string): SkillComparisonEntry | null => {
    const name = normalizeCanonicalSkill(raw);
    if (!name) return null;
    const key = name.toLowerCase();
    let entry = map.get(key);
    if (!entry) {
      entry = {
        key,
        skillName: name,
        inProfile: false,
        inResume: false,
        evidenceLevels: [],
        excerpts: [],
        jobRequirement: 'NONE',
      };
      map.set(key, entry);
    }
    return entry;
  };

  for (const s of profileSkills) {
    const e = ensure(s);
    if (e) e.inProfile = true;
  }

  for (const s of parsed?.parsedData?.skills ?? []) {
    const label = s.normalizedName || s.name || '';
    const e = ensure(label);
    if (e) e.inResume = true;
  }

  for (const s of jobRequiredSkills) {
    const e = ensure(s);
    if (e) e.jobRequirement = 'REQUIRED';
  }

  for (const s of jobPreferredSkills) {
    const e = ensure(s);
    if (e && e.jobRequirement === 'NONE') e.jobRequirement = 'PREFERRED';
  }

  const projects = parsed?.parsedData?.projects ?? [];
  const experiences = parsed?.parsedData?.experiences ?? [];
  const educations = parsed?.parsedData?.educations ?? [];

  for (const entry of map.values()) {
    const levels = new Set<SkillEvidenceLevel>();
    const excerpts: string[] = [];

    for (const proj of projects) {
      const text = [proj.title, proj.summary, ...(proj.techStack ?? [])].filter(Boolean).join(' ');
      if (textContainsSkillEvidence(text, entry.skillName)) {
        levels.add('PROJECT_EVIDENCE');
        if (proj.summary && excerpts.length < 2) {
          excerpts.push(`Project: ${shortenExcerpt(proj.summary)}`);
        } else if (proj.title && excerpts.length < 2) {
          excerpts.push(`Project: ${shortenExcerpt(proj.title)}`);
        }
      }
    }

    for (const exp of experiences) {
      const text = [exp.title, exp.company, exp.descriptionSummary].filter(Boolean).join(' ');
      if (textContainsSkillEvidence(text, entry.skillName)) {
        levels.add('EXPERIENCE_EVIDENCE');
        if (exp.descriptionSummary && excerpts.length < 2) {
          excerpts.push(`Experience: ${shortenExcerpt(exp.descriptionSummary)}`);
        }
      }
    }

    for (const edu of educations) {
      const text = [edu.degree, edu.fieldOfStudy, edu.institution].filter(Boolean).join(' ');
      if (textContainsSkillEvidence(text, entry.skillName)) {
        levels.add('EDUCATION_EVIDENCE');
      }
    }

    if (levels.size === 0) {
      levels.add(entry.inResume ? 'LISTED_ONLY' : 'NOT_DETECTED');
    }

    entry.evidenceLevels = Array.from(levels);
    entry.excerpts = excerpts;
  }

  return Array.from(map.values()).sort((a, b) => {
    const rankReq = (r: SkillComparisonEntry['jobRequirement']) => (r === 'REQUIRED' ? 0 : r === 'PREFERRED' ? 1 : 2);
    const diff = rankReq(a.jobRequirement) - rankReq(b.jobRequirement);
    if (diff !== 0) return diff;
    return a.skillName.localeCompare(b.skillName);
  });
}

export interface BulletCoachFinding {
  id: string;
  section: 'Project' | 'Experience';
  contextTitle: string;
  originalStatement: string;
  issue: string;
  whyItMatters: string;
  recommendedImprovement: string;
  suggestedStructure: string;
}

const GENERIC_STARTERS = ['worked on', 'helped with', 'responsible for', 'involved in', 'assisted with', 'did '];
const STRONG_ACTION_VERBS = [
  'built', 'implemented', 'designed', 'developed', 'created', 'engineered', 'automated',
  'optimized', 'integrated', 'refactored', 'tested', 'deployed', 'reduced', 'improved',
  'architected', 'led', 'migrated', 'delivered', 'authored', 'analyzed',
];

/**
 * Deterministic, evidence-safe bullet-level coaching.
 * Never invents metrics, percentages, user counts, or achievements.
 */
export function analyzeBulletStatements(parsed: ResumeParseResponse | null | undefined): BulletCoachFinding[] {
  if (!parsed || parsed.parseStatus !== 'PARSED' || !parsed.parsedData) return [];

  const findings: BulletCoachFinding[] = [];
  const candidates: { section: 'Project' | 'Experience'; title: string; text: string }[] = [];

  for (const p of parsed.parsedData.projects ?? []) {
    if (p.summary?.trim()) {
      candidates.push({ section: 'Project', title: p.title || 'Project', text: p.summary.trim() });
    }
  }
  for (const e of parsed.parsedData.experiences ?? []) {
    if (e.descriptionSummary?.trim()) {
      candidates.push({ section: 'Experience', title: e.title || e.company || 'Experience', text: e.descriptionSummary.trim() });
    }
  }

  candidates.forEach((c, idx) => {
    const sentences = c.text
      .split(/[\n•;]+|\.(?=\s|$)/)
      .map((s) => s.trim())
      .filter((s) => s.length >= 12);

    sentences.forEach((sentence, sIdx) => {
      const lower = sentence.toLowerCase();
      const firstWord = lower.split(/\s+/)[0] ?? '';
      const startsGeneric = GENERIC_STARTERS.some((g) => lower.startsWith(g));
      const startsStrongVerb = STRONG_ACTION_VERBS.includes(firstWord);
      const wordCount = sentence.split(/\s+/).length;
      const hasOutcomeCue = /\b(to|so that|enabling|improving|reducing|resulting|achieving|supporting)\b/i.test(sentence);

      if (startsGeneric || !startsStrongVerb) {
        findings.push({
          id: `${idx}-${sIdx}-verb`,
          section: c.section,
          contextTitle: c.title,
          originalStatement: sentence,
          issue: startsGeneric ? 'Generic opening phrase' : 'Unclear individual action verb',
          whyItMatters: 'Recruiters scan quickly for what you specifically built or changed, rather than passive involvement.',
          recommendedImprovement: 'Start with a concrete action verb describing your exact contribution and technologies used.',
          suggestedStructure: 'Implemented [specific feature] using [technology] to achieve [verified outcome].',
        });
      } else if (wordCount > 36) {
        findings.push({
          id: `${idx}-${sIdx}-len`,
          section: c.section,
          contextTitle: c.title,
          originalStatement: sentence,
          issue: 'Overly long statement',
          whyItMatters: 'Dense statements bury technical ownership and outcomes during fast review.',
          recommendedImprovement: `Split this ${wordCount}-word statement into two focused bullets: implementation and verified result.`,
          suggestedStructure: 'Built [component] with [stack]. Verified [test/result] for [use case].',
        });
      } else if (!hasOutcomeCue) {
        findings.push({
          id: `${idx}-${sIdx}-outcome`,
          section: c.section,
          contextTitle: c.title,
          originalStatement: sentence,
          issue: 'Missing outcome or purpose context',
          whyItMatters: 'Explaining why a feature mattered makes technical work easier to evaluate without inventing numbers.',
          recommendedImprovement: 'Add the real purpose, problem solved, or verified result (only if accurate to your work).',
          suggestedStructure: '[Action verb] [feature/system] using [tech] to [problem solved or verified outcome].',
        });
      }
    });
  });

  return findings.slice(0, 12);
}

export interface VersionScoreDiff {
  compatible: boolean;
  deltaPercentagePoints: number | null;
  note: string;
}

export function compareVersionScores(
  scoreA: number | null | undefined,
  algoA: string | null | undefined,
  scoreB: number | null | undefined,
  algoB: string | null | undefined,
  sameJob: boolean
): VersionScoreDiff {
  if (!sameJob) {
    return { compatible: false, deltaPercentagePoints: null, note: 'Both analyses must target the same job.' };
  }
  if (scoreA === null || scoreA === undefined || scoreB === null || scoreB === undefined) {
    return { compatible: false, deltaPercentagePoints: null, note: 'Insufficient analysis data for comparison.' };
  }
  if (!Number.isFinite(scoreA) || !Number.isFinite(scoreB)) {
    return { compatible: false, deltaPercentagePoints: null, note: 'Invalid score value.' };
  }
  if (algoA && algoB && algoA !== algoB) {
    return { compatible: false, deltaPercentagePoints: null, note: 'Algorithm versions differ; direct diff omitted.' };
  }
  const delta = Number((scoreB - scoreA).toFixed(1));
  return {
    compatible: true,
    deltaPercentagePoints: delta,
    note: `${delta > 0 ? '+' : ''}${delta.toFixed(1)} percentage points`,
  };
}
