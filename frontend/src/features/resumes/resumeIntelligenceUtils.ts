import type { ResumeParseResponse } from '../../api/models';

export interface HealthDimension {
  key: string;
  label: string;
  weight: number;
  score: number | null;
  status: 'STRONG' | 'FAIR' | 'MISSING' | 'UNAVAILABLE';
  evidence: string;
}

export interface ResumeHealthReport {
  version: string;
  overallScore: number | null;
  dimensions: HealthDimension[];
  summary: string;
}

export interface AtsReadabilityCheck {
  id: string;
  label: string;
  status: 'PASS' | 'ISSUE' | 'UNAVAILABLE';
  detail: string;
}

export interface ImprovementSuggestion {
  id: string;
  priority: 'HIGH' | 'RECOMMENDED' | 'OPTIONAL';
  section: string;
  issue: string;
  action: string;
}

export interface ResumeComparisonResult {
  addedSkills: string[];
  removedSkills: string[];
  sharedSkills: string[];
  educationDelta: number;
  experienceDelta: number;
  projectDelta: number;
  healthA: number | null;
  healthB: number | null;
}

/**
 * Deterministic, explainable resume health rubric calculated strictly from
 * persisted ResumeParseResponse evidence. Never fabricates missing data and
 * does not penalize fresh graduates who show projects instead of full-time roles.
 */
export function evaluateResumeHealth(parsed: ResumeParseResponse | null | undefined): ResumeHealthReport {
  if (!parsed || parsed.parseStatus !== 'PARSED' || !parsed.parsedData) {
    return {
      version: 'v1.0-deterministic',
      overallScore: null,
      dimensions: [],
      summary: 'Insufficient information. Parse this resume to generate a transparent health breakdown.',
    };
  }

  const d = parsed.parsedData;
  const skillCount = d.skills?.length ?? 0;
  const eduCount = d.educations?.length ?? 0;
  const expCount = d.experiences?.length ?? 0;
  const projCount = d.projects?.length ?? 0;
  const conf = (parsed.overallConfidence || '').toUpperCase();
  const warnings = parsed.warnings?.length ?? 0;

  const dimensions: HealthDimension[] = [
    {
      key: 'skills',
      label: 'Technical skills',
      weight: 30,
      score: skillCount >= 8 ? 100 : skillCount >= 4 ? 75 : skillCount > 0 ? 45 : 0,
      status: skillCount >= 4 ? 'STRONG' : skillCount > 0 ? 'FAIR' : 'MISSING',
      evidence: skillCount > 0 ? `${skillCount} skill(s) extracted` : 'No technical skills extracted',
    },
    {
      key: 'education',
      label: 'Education',
      weight: 20,
      score: eduCount > 0 ? 100 : 0,
      status: eduCount > 0 ? 'STRONG' : 'MISSING',
      evidence: eduCount > 0 ? `${eduCount} education entry(s) found` : 'No education section extracted',
    },
    {
      key: 'evidence',
      label: 'Experience / projects',
      weight: 25,
      // Fresh-graduate safe: strong projects satisfy evidence even without full-time roles.
      score: expCount > 0 && projCount > 0 ? 100 : expCount > 0 || projCount >= 2 ? 90 : projCount === 1 ? 65 : 0,
      status: expCount > 0 || projCount >= 2 ? 'STRONG' : projCount === 1 ? 'FAIR' : 'MISSING',
      evidence: `${expCount} experience(s), ${projCount} project(s) extracted`,
    },
    {
      key: 'confidence',
      label: 'Extraction confidence',
      weight: 15,
      score: conf === 'HIGH' ? 100 : conf === 'MEDIUM' ? 70 : conf === 'LOW' ? 40 : null,
      status: conf === 'HIGH' ? 'STRONG' : conf === 'MEDIUM' ? 'FAIR' : conf === 'LOW' ? 'MISSING' : 'UNAVAILABLE',
      evidence: conf ? `Parser confidence: ${conf}` : 'Confidence unavailable',
    },
    {
      key: 'cleanliness',
      label: 'Extraction cleanliness',
      weight: 10,
      score: warnings === 0 ? 100 : warnings <= 2 ? 70 : 40,
      status: warnings === 0 ? 'STRONG' : warnings <= 2 ? 'FAIR' : 'MISSING',
      evidence: warnings === 0 ? 'No parser warnings' : `${warnings} extraction warning(s)`,
    },
  ];

  let weightedSum = 0;
  let totalWeight = 0;
  for (const dim of dimensions) {
    if (dim.score != null) {
      weightedSum += dim.score * dim.weight;
      totalWeight += dim.weight;
    }
  }
  const overallScore = totalWeight > 0 ? Math.round(weightedSum / totalWeight) : null;

  return {
    version: 'v1.0-deterministic',
    overallScore,
    dimensions,
    summary:
      overallScore == null
        ? 'Insufficient information to compute score.'
        : overallScore >= 85
          ? 'Strong structured resume evidence extracted.'
          : overallScore >= 65
            ? 'Solid baseline with clear opportunities to strengthen sections.'
            : 'Key sections are missing or lightly extracted. Review suggestions below.',
  };
}

/**
 * Internal ATS readability checks strictly grounded in observable parse output.
 * Never claims layout/table issues that the parser cannot measure.
 */
export function evaluateAtsReadability(parsed: ResumeParseResponse | null | undefined): AtsReadabilityCheck[] {
  if (!parsed) {
    return [
      { id: 'extract', label: 'Extractable text', status: 'UNAVAILABLE', detail: 'Resume has not been parsed yet.' },
    ];
  }
  if (parsed.parseStatus !== 'PARSED' || !parsed.parsedData) {
    return [
      {
        id: 'extract',
        label: 'Extractable text',
        status: 'ISSUE',
        detail: parsed.errorSummary || 'Could not extract readable text. Upload a text-based PDF or DOCX.',
      },
    ];
  }
  const d = parsed.parsedData;
  return [
    {
      id: 'format',
      label: 'Supported text format',
      status: parsed.detectedFormat === 'PDF' || parsed.detectedFormat === 'DOCX' ? 'PASS' : 'UNAVAILABLE',
      detail: parsed.detectedFormat ? `Detected format: ${parsed.detectedFormat}` : 'Format unknown',
    },
    {
      id: 'skills',
      label: 'Skills recognized',
      status: (d.skills?.length ?? 0) > 0 ? 'PASS' : 'ISSUE',
      detail: (d.skills?.length ?? 0) > 0 ? `${d.skills.length} technical skill(s) recognized` : 'Add a clearly titled Skills section.',
    },
    {
      id: 'edu',
      label: 'Education recognized',
      status: (d.educations?.length ?? 0) > 0 ? 'PASS' : 'ISSUE',
      detail: (d.educations?.length ?? 0) > 0 ? `${d.educations.length} education entry(s) recognized` : 'Use standard heading "Education".',
    },
    {
      id: 'exp',
      label: 'Experience / projects recognized',
      status: (d.experiences?.length ?? 0) > 0 || (d.projects?.length ?? 0) > 0 ? 'PASS' : 'ISSUE',
      detail: `${d.experiences?.length ?? 0} experience(s), ${d.projects?.length ?? 0} project(s) recognized`,
    },
    {
      id: 'warnings',
      label: 'Parser warnings',
      status: (parsed.warnings?.length ?? 0) === 0 ? 'PASS' : 'ISSUE',
      detail: (parsed.warnings?.length ?? 0) === 0 ? 'No extraction warnings reported.' : `${parsed.warnings.length} warning(s) reported during parsing.`,
    },
  ];
}

export function buildImprovementSuggestions(parsed: ResumeParseResponse | null | undefined): ImprovementSuggestion[] {
  if (!parsed || parsed.parseStatus !== 'PARSED' || !parsed.parsedData) {
    return [
      {
        id: 'parse-required',
        priority: 'HIGH',
        section: 'Document',
        issue: 'Resume has not been successfully analyzed yet.',
        action: 'Run parsing on a text-based PDF or DOCX to unlock section-level guidance.',
      },
    ];
  }
  const d = parsed.parsedData;
  const out: ImprovementSuggestion[] = [];

  if ((d.skills?.length ?? 0) < 5) {
    out.push({
      id: 'skills-depth',
      priority: 'HIGH',
      section: 'Skills',
      issue: `Only ${d.skills?.length ?? 0} technical skill(s) were extracted.`,
      action: 'List the programming languages, frameworks, databases, and tools you genuinely use under a clear Skills heading.',
    });
  }
  if ((d.educations?.length ?? 0) === 0) {
    out.push({
      id: 'edu-missing',
      priority: 'HIGH',
      section: 'Education',
      issue: 'No education entries were extracted.',
      action: 'Add your institution, degree, field of study, and graduation year using standard text.',
    });
  }
  if ((d.experiences?.length ?? 0) === 0 && (d.projects?.length ?? 0) < 2) {
    out.push({
      id: 'evidence-light',
      priority: 'HIGH',
      section: 'Projects / Experience',
      issue: 'Limited hands-on experience or project evidence detected.',
      action: 'Document real internships or 2+ technical projects with stack details and actual outcomes.',
    });
  }
  if ((parsed.warnings?.length ?? 0) > 0) {
    out.push({
      id: 'warnings-review',
      priority: 'RECOMMENDED',
      section: 'Formatting',
      issue: `${parsed.warnings.length} parsing warning(s) detected.`,
      action: 'Review the warnings list and ensure dates and section headings are written clearly.',
    });
  }
  if (out.length === 0) {
    out.push({
      id: 'outcome-polish',
      priority: 'OPTIONAL',
      section: 'Impact',
      issue: 'Core sections parsed cleanly.',
      action: 'Verify every experience or project bullet highlights your actual contribution and measurable results.',
    });
  }
  return out;
}

export function compareParsedResumes(
  parsedA: ResumeParseResponse | null | undefined,
  parsedB: ResumeParseResponse | null | undefined
): ResumeComparisonResult {
  const normSet = (p: ResumeParseResponse | null | undefined) => {
    const map = new Map<string, string>();
    for (const s of p?.parsedData?.skills ?? []) {
      const label = (s.normalizedName || s.name || '').trim();
      if (label) map.set(label.toLowerCase(), label);
    }
    return map;
  };
  const mapA = normSet(parsedA);
  const mapB = normSet(parsedB);

  const addedSkills: string[] = [];
  const removedSkills: string[] = [];
  const sharedSkills: string[] = [];

  for (const [k, v] of mapB.entries()) {
    if (mapA.has(k)) sharedSkills.push(v);
    else addedSkills.push(v);
  }
  for (const [k, v] of mapA.entries()) {
    if (!mapB.has(k)) removedSkills.push(v);
  }

  return {
    addedSkills: addedSkills.sort(),
    removedSkills: removedSkills.sort(),
    sharedSkills: sharedSkills.sort(),
    educationDelta: (parsedB?.parsedData?.educations?.length ?? 0) - (parsedA?.parsedData?.educations?.length ?? 0),
    experienceDelta: (parsedB?.parsedData?.experiences?.length ?? 0) - (parsedA?.parsedData?.experiences?.length ?? 0),
    projectDelta: (parsedB?.parsedData?.projects?.length ?? 0) - (parsedA?.parsedData?.projects?.length ?? 0),
    healthA: evaluateResumeHealth(parsedA).overallScore,
    healthB: evaluateResumeHealth(parsedB).overallScore,
  };
}
