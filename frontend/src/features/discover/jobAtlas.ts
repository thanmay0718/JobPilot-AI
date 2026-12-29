import type { PublicJobSummaryItem as Job } from '../../api/models';

type Located = Pick<Job, 'id' | 'locations' | 'workMode'>;
export type Region = { code: string; name: string; ids: Set<string>; cities: Map<string, Set<string>> };
const countryNames = new Intl.DisplayNames(['en'], { type: 'region', fallback: 'none' });
const cityAliases: Record<string, string> = {
  bangalore: 'Bengaluru', bengaluru: 'Bengaluru', gurgaon: 'Gurugram', gurugram: 'Gurugram',
  vizag: 'Visakhapatnam', visakhapatnam: 'Visakhapatnam',
};

export function indexLocations(jobs: Located[]) {
  const regions = new Map<string, Region>();
  function add(code: string, name: string, id: string, city?: string) {
    let group = regions.get(code);
    if (!group) {
      group = {code, name, ids: new Set(), cities: new Map()};
      regions.set(code, group);
    }
    group.ids.add(id);
    if (city && !/^(remote|anywhere|worldwide|unspecified)$/i.test(city)) {
      const label = cityAliases[city.toLowerCase()] ?? city;
      if (!group.cities.has(label)) group.cities.set(label, new Set());
      group.cities.get(label)!.add(id);
    }
  }
  for (const job of jobs) {
    let mapped = false;
    let remote = job.workMode === 'REMOTE';
    for (const loc of job.locations ?? []) {
      remote ||= loc.remote;
      const city = loc.city?.trim();
      // The API can supply the company's country when only "Remote" is known.
      if (loc.remote && !city && !loc.state && !loc.rawLocationText?.replace(/remote|worldwide|anywhere|global|[\s,()-]/gi, '')) continue;
      const code = loc.countryCode?.trim().toUpperCase() ?? '';
      const name = /^[A-Z]{2}$/.test(code) && code !== 'ZZ' ? countryNames.of(code) : undefined;
      if (!name) continue;
      add(code, name, job.id, city);
      mapped = true;
    }
    if (remote) add('remote', 'Remote', job.id);
    if (!mapped && !remote) add('unknown', 'Location unspecified', job.id);
  }
  return [...regions.values()].sort((a,b) => b.ids.size - a.ids.size || a.name.localeCompare(b.name));
}

export async function collectMapJobs<T extends {id: string}>(
  fetchPage: (page: number) => Promise<{content: T[]; totalPages: number; totalElements: number}>,
  current: () => boolean
) {
  const jobs = new Map<string, T>();
  let page = 0;
  while (current()) {
    const result = await fetchPage(page++);
    if (!current()) return null;
    for (const job of result.content) jobs.set(job.id, job);
    if (page >= result.totalPages) {
      if (jobs.size !== result.totalElements) throw new Error('Listings changed. Refresh the map.');
      return [...jobs.values()];
    }
    if (!result.content.length) throw new Error('Incomplete job data.');
  }
  return null;
}
