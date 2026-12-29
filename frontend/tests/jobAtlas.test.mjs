import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { collectMapJobs, indexLocations } from '../src/features/discover/jobAtlas.ts';

const at = (countryCode, city, remote = false) => ({countryCode, city, remote});
const opening = (id, ...locations) => ({id, locations});

test('counts a multi-city job once per country and merges aliases', () => {
  const regions = indexLocations([
    opening('one', at('IN','Bangalore'), at('IN','Hyderabad'), at('US','Seattle')),
    opening('two', at('in','Bengaluru')),
  ]);
  assert.deepEqual(regions.map(r => [r.code,r.ids.size]), [['IN',2],['US',1]]);
  assert.equal(regions[0].cities.get('Bengaluru').size,2);
  assert.deepEqual([...regions[0].cities.get('Hyderabad')],['one']);
});

test('generic remote rows ignore company fallback country and missing locations remain accessible', () => {
  const regions = indexLocations([
    opening('a',{...at('IN',null,true),rawLocationText:'Remote'}),
    opening('b'), opening('c', at('ZZ', null)), opening('d', at('US','Seattle',true))
  ]);
  assert.deepEqual(Object.fromEntries(regions.map(r => [r.code,r.ids.size])), {remote:2, unknown:2, US:1});
});

test('all pages contribute, including a location unique to the last page', async () => {
  const jobs = Array.from({length:201},(_,i)=>opening(i,at(i===200?'JP':'IN',null)));
  const result = await collectMapJobs(async page => ({
    content:jobs.slice(page*100,page*100+100), totalPages:3, totalElements:201
  }),()=>true);
  assert.equal(result.length,201);
  assert.equal(indexLocations(result).find(r => r.code==='JP').ids.size,1);
});

test('discard superseded searches and reject overlapping partial results', async () => {
  let active = true;
  const result = await collectMapJobs(async ()=>{
    active = false;
    return {content:[],totalPages:1,totalElements:0};
  },()=>active);
  assert.equal(result,null);
  await assert.rejects(collectMapJobs(async ()=>({content:[opening(1)],totalPages:2,totalElements:2}),()=>true));
});

test('country shapes and markers agree on representative locations', () => {
  const {paths,pins} = JSON.parse(readFileSync(new URL('../src/features/discover/world.json',import.meta.url)));
  for (const code of ['IN','US','GB','BR','JP','DE','CA','AU','ZA']) {
    const [x,y] = pins[code];
    const points = Array.from(paths[code].matchAll(/(\d+),(\d+)/g),m=>[Number(m[1]),Number(m[2])]);
    assert.ok(points.some(([a,b])=>a<x && b<y) && points.some(([a,b])=>a>x && b>y),code);
  }
});
