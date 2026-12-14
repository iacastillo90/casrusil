import { readFileSync } from 'node:fs';
const [file, filter, n] = process.argv.slice(2);
for (const r of JSON.parse(readFileSync(file, 'utf8'))) {
  if (filter && !r.route.match(new RegExp(filter))) continue;
  console.log(`### ${r.route} -> ${r.finalUrl} | ${r.h1}`);
  console.log('API:', r.api.filter(a=>!/auth\/me|notifications|indicators|sii\/status|financial-shield/.test(a.p) || a.s>=400).map(a=>`${a.m} ${a.p} ${a.s}${a.s>=400?' '+a.body.slice(0,160):''}`).join(' ; '));
  if (r.console.length) console.log('CONSOLE:', r.console.slice(0,3).join(' || '));
  console.log('TEXT:', r.text.replace(/\n+/g,' | ').slice(0, +(n||1500)));
}
