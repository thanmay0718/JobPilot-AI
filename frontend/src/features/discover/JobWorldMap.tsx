import { useEffect, useRef, useState } from 'react';
import type { Region } from './jobAtlas';
import world from './world.json';
import './jobWorldMap.css';

const pins: Record<string, number[]> = world.pins;
const shapes = Object.entries(world.paths);
const jobCount = (count: number) => count.toLocaleString() + (count === 1 ? ' job' : ' jobs');

export function JobWorldMap({ regions, total, selection, city, choose }: {
  regions: Region[]; total: number; selection: string; city: string;
  choose: (code: string, city?: string) => void;
}) {
  const [hover, setHover] = useState('');
  const viewport = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const el = viewport.current;
    if (el) el.scrollLeft = (el.scrollWidth - el.clientWidth) / 2;
  }, [selection]);
  const [search, setSearch] = useState('');
  const countries = regions.filter(r => r.code.length === 2);
  const active = regions.find(r => r.code === selection);
  const focus = countries.find(r => r.code === hover) ?? active;
  const max = Math.max(1, ...countries.map(r => r.ids.size));
  const filtered = countries.filter(r => r.name.toLowerCase().includes(search.trim().toLowerCase()));
  const center = pins[selection];
  const scale = center ? 2.4 : 1;
  const left = Math.max(0, Math.min(1080 - 1080/scale, (center?.[0] ?? 0) - 540/scale));
  const top = Math.max(0, Math.min(450 - 450/scale, (center?.[1] ?? 0) - 225/scale));
  const pick = (code: string) => { setHover(''); setSearch(''); choose(code); };

  return <section className="ja" aria-label="Jobs on the map">
    <header>
      <div><h3>Jobs on the map</h3>
        <p>{jobCount(total)} · {countries.length} {countries.length === 1 ? 'country' : 'countries'}</p>
      </div>
      <button type="button" onClick={() => pick('')}>↺  World view</button>
    </header>
      <div className="ja-window" ref={viewport}>
      <div className="ja-map" onMouseLeave={() => setHover('')}>
        <svg viewBox={`${left} ${top} ${1080/scale} ${450/scale}`} aria-hidden="true">
          {shapes.map(([code, path]) => {
            const r = countries.find(item => item.code === code);
            return <path key={code} d={path} fillRule="evenodd"
              className={r ? focus?.code === code ? 'ja-focus' : 'ja-live' : ''}
              onMouseEnter={() => setHover(r ? code : '')}
              onClick={r ? () => pick(code) : undefined} />;
          })}
        </svg>
        {countries.map(r => {
          const pin = pins[r.code];
          if (!pin) return null;
          const count = r.ids.size;
          const size = 20 + Math.round(28 * Math.sqrt(count / max));
          const x = ((pin[0] ?? 0) - left) * scale / 10.8;
          const y = ((pin[1] ?? 0) - top) * scale / 4.5;
          if (x < 0 || x > 100 || y < 0 || y > 100) return null;
          return <button key={r.code} type="button" className="ja-pin"
            aria-pressed={selection === r.code} aria-label={r.name + ', ' + jobCount(count)}
            title={r.name + ' · ' + jobCount(count)}
            onFocus={() => setHover(r.code)} onBlur={() => setHover('')}
            onMouseEnter={() => setHover(r.code)} onClick={() => pick(r.code)}
            style={{left:x+'%',top:y+'%',width:size,height:size,zIndex:focus === r ? 5 : 1}}>
              {count}
          </button>;
        })}
      </div>
    </div>
    <div className="ja-tools">
      <strong aria-live="polite">{focus ? focus.name + ' · ' + jobCount(focus.ids.size) : 'Choose a country to explore openings'}</strong>
      <input type="search" placeholder="Find a country" aria-label="Find a country" value={search}
        onChange={e => setSearch(e.target.value)} />
    </div>
    {countries.length > 0 && (!active || search) && <div className="ja-directory">
      {filtered.map(r => <button type="button" key={r.code} onClick={() => pick(r.code)}
          aria-pressed={selection === r.code}>
        {r.name}<span><i style={{width:100*r.ids.size/max+'%'}} /></span>
        <b>{r.ids.size}</b>
      </button>)}
      {!filtered.length && <p>No matching countries</p>}
    </div>}
    <footer>
      {regions.filter(r => r.code.length > 2).map(r => <button key={r.code} type="button"
        aria-pressed={selection === r.code} onClick={() => pick(r.code)}>{r.name} · {r.ids.size}</button>)}
      {active && active.cities.size > 0 && <select aria-label="Filter by city" value={city}
          onChange={e => choose(active.code, e.target.value)}>
        <option value="">All cities in {active.name}</option>
        {[...active.cities].sort(([a],[b])=>a.localeCompare(b)).map(([name, ids]) =>
          <option key={name} value={name}>{name} ({ids.size})</option>)}
      </select>}
      <button type="button" className="ja-show" onClick={() => {
        if (!selection) pick('all');
        requestAnimationFrame(() => document.getElementById('ja-results')?.scrollIntoView({block:'start'}));
      }}>Show {jobCount(active?.cities.get(city)?.size ?? active?.ids.size ?? total)} ↓</button>
    </footer>
    <p>Multi-location jobs can appear in more than one country. Each opening counts once in the total.</p>
  </section>;
}
