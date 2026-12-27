import type { RoleCategory } from '../api/models';

export interface RoleOption {
  label: string;
  roleCategory?: RoleCategory;
  aliases: string[];
}

export const ROLE_CATALOG: RoleOption[] = [
  { label: 'Software Engineer', roleCategory: 'SDE_SOFTWARE_ENGINEER', aliases: ['sde', 'swe', 'software developer'] },
  { label: 'Software Development Engineer', roleCategory: 'SDE_SOFTWARE_ENGINEER', aliases: ['sde 1', 'sde-1', 'sde'] },
  { label: 'Java Backend Developer', roleCategory: 'JAVA_BACKEND_DEVELOPER', aliases: ['java', 'spring boot', 'backend java'] },
  { label: 'Java Developer', aliases: ['java', 'core java', 'j2ee'] },
  { label: 'Java Full Stack Developer', aliases: ['java', 'full stack', 'spring react'] },
  { label: 'Spring Boot Developer', aliases: ['spring', 'java', 'microservices'] },
  { label: 'Full Stack Developer', roleCategory: 'FULL_STACK_DEVELOPER', aliases: ['fullstack', 'mern', 'mean'] },
  { label: 'Software Engineering Intern', roleCategory: 'SOFTWARE_ENGINEERING_INTERN', aliases: ['intern', 'sde intern', 'summer intern'] },
  { label: 'Graduate Engineer Trainee', roleCategory: 'GRADUATE_ENGINEER_TRAINEE', aliases: ['get', 'fresher', 'trainee'] },
  { label: 'Associate Software Engineer', aliases: ['ase', 'junior engineer', 'entry level'] },
  { label: 'Backend Developer', aliases: ['api', 'server side', 'backend engineer'] },
  { label: 'Frontend Developer', aliases: ['ui developer', 'react', 'web developer'] },
  { label: 'React Developer', aliases: ['reactjs', 'frontend', 'typescript'] },
  { label: 'Node.js Developer', aliases: ['node', 'javascript', 'express'] },
  { label: 'Python Developer', aliases: ['python', 'django', 'fastapi', 'flask'] },
  { label: 'Mobile Application Developer', aliases: ['mobile', 'flutter', 'react native'] },
  { label: 'Android Developer', aliases: ['kotlin', 'android'] },
  { label: 'iOS Developer', aliases: ['swift', 'ios'] },
  { label: 'DevOps Engineer', aliases: ['cicd', 'docker', 'kubernetes'] },
  { label: 'Cloud Engineer', aliases: ['aws', 'azure', 'gcp'] },
  { label: 'Site Reliability Engineer', aliases: ['sre', 'infrastructure', 'observability'] },
  { label: 'Data Analyst', aliases: ['analytics', 'sql', 'bi'] },
  { label: 'Data Engineer', aliases: ['etl', 'spark', 'pipelines'] },
  { label: 'Data Scientist', aliases: ['ml', 'statistics', 'python'] },
  { label: 'Business Intelligence Analyst', aliases: ['bi', 'power bi', 'tableau'] },
  { label: 'Machine Learning Engineer', aliases: ['ml', 'ai', 'deep learning'] },
  { label: 'AI Engineer', aliases: ['llm', 'generative ai', 'nlp'] },
  { label: 'QA Engineer', aliases: ['testing', 'quality assurance', 'sdet'] },
  { label: 'Automation Test Engineer', aliases: ['selenium', 'playwright', 'cypress'] },
  { label: 'Cybersecurity Analyst', aliases: ['security', 'infosec', 'soc'] },
  { label: 'Business Analyst', aliases: ['ba', 'requirements'] },
  { label: 'Product Analyst', aliases: ['product', 'metrics'] },
  { label: 'Technology Intern', aliases: ['tech intern', 'it intern'] },
];

export interface LocationOption {
  city: string;
  state: string | null;
  countryCode: string;
  remoteRegion: boolean;
  aliases: string[];
}

export const LOCATION_CATALOG: LocationOption[] = [
  { city: 'Hyderabad', state: 'Telangana', countryCode: 'IN', remoteRegion: false, aliases: ['hyd', 'secunderabad'] },
  { city: 'Bengaluru', state: 'Karnataka', countryCode: 'IN', remoteRegion: false, aliases: ['bangalore', 'blr', 'bengalooru'] },
  { city: 'Chennai', state: 'Tamil Nadu', countryCode: 'IN', remoteRegion: false, aliases: ['madras', 'maa'] },
  { city: 'Pune', state: 'Maharashtra', countryCode: 'IN', remoteRegion: false, aliases: ['pnq'] },
  { city: 'Mumbai', state: 'Maharashtra', countryCode: 'IN', remoteRegion: false, aliases: ['bombay', 'bom'] },
  { city: 'Navi Mumbai', state: 'Maharashtra', countryCode: 'IN', remoteRegion: false, aliases: ['vashi', 'belapur'] },
  { city: 'Delhi', state: 'Delhi', countryCode: 'IN', remoteRegion: false, aliases: ['ncr', 'delhi ncr'] },
  { city: 'New Delhi', state: 'Delhi', countryCode: 'IN', remoteRegion: false, aliases: ['ndls', 'delhi'] },
  { city: 'Gurugram', state: 'Haryana', countryCode: 'IN', remoteRegion: false, aliases: ['gurgaon', 'ggn'] },
  { city: 'Noida', state: 'Uttar Pradesh', countryCode: 'IN', remoteRegion: false, aliases: ['ncr'] },
  { city: 'Greater Noida', state: 'Uttar Pradesh', countryCode: 'IN', remoteRegion: false, aliases: ['ncr'] },
  { city: 'Kolkata', state: 'West Bengal', countryCode: 'IN', remoteRegion: false, aliases: ['calcutta', 'ccu'] },
  { city: 'Ahmedabad', state: 'Gujarat', countryCode: 'IN', remoteRegion: false, aliases: ['amd'] },
  { city: 'Kochi', state: 'Kerala', countryCode: 'IN', remoteRegion: false, aliases: ['cochin'] },
  { city: 'Coimbatore', state: 'Tamil Nadu', countryCode: 'IN', remoteRegion: false, aliases: ['cbe'] },
  { city: 'Mysuru', state: 'Karnataka', countryCode: 'IN', remoteRegion: false, aliases: ['mysore'] },
  { city: 'Visakhapatnam', state: 'Andhra Pradesh', countryCode: 'IN', remoteRegion: false, aliases: ['vizag', 'vtg'] },
  { city: 'Vijayawada', state: 'Andhra Pradesh', countryCode: 'IN', remoteRegion: false, aliases: ['vja'] },
  { city: 'Guntur', state: 'Andhra Pradesh', countryCode: 'IN', remoteRegion: false, aliases: [] },
  { city: 'Tirupati', state: 'Andhra Pradesh', countryCode: 'IN', remoteRegion: false, aliases: [] },
  { city: 'Bhubaneswar', state: 'Odisha', countryCode: 'IN', remoteRegion: false, aliases: ['bbsr'] },
  { city: 'Indore', state: 'Madhya Pradesh', countryCode: 'IN', remoteRegion: false, aliases: [] },
  { city: 'Jaipur', state: 'Rajasthan', countryCode: 'IN', remoteRegion: false, aliases: [] },
  { city: 'Chandigarh', state: 'Chandigarh', countryCode: 'IN', remoteRegion: false, aliases: ['mohali', 'panchkula'] },
  { city: 'Thiruvananthapuram', state: 'Kerala', countryCode: 'IN', remoteRegion: false, aliases: ['trivandrum'] },
  { city: 'Remote India', state: null, countryCode: 'IN', remoteRegion: true, aliases: ['remote', 'wfh', 'work from home'] },
  { city: 'Remote', state: null, countryCode: 'IN', remoteRegion: true, aliases: ['remote worldwide', 'wfh'] },
];

export function formatLocationLabel(loc: { city: string; state?: string | null; countryCode: string; remoteRegion?: boolean }): string {
  if (loc.remoteRegion && loc.city.toLowerCase().startsWith('remote')) {
    return loc.city;
  }
  return [loc.city, loc.state, loc.countryCode === 'IN' ? 'India' : loc.countryCode]
    .filter(Boolean)
    .join(', ');
}
