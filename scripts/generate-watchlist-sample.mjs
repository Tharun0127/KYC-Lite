#!/usr/bin/env node
/**
 * Regenerates backend/screening-service/src/main/resources/watchlist/ofac-sdn-sample.csv.
 *
 * The committed sample is synthetic. Redistributing OFAC's published list inside a
 * public portfolio repository invites someone to mistake it for a maintained copy, and
 * a stale sanctions list is worse than an obviously fictional one. The generator uses a
 * fixed seed so the file is reproducible and diffs stay reviewable.
 *
 * The first few rows are pinned: the demo seed data screens against them, so a
 * regenerated file must keep producing the same two sanctions matches.
 *
 *   node scripts/generate-watchlist-sample.mjs
 */
import { writeFileSync, mkdirSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const TARGET_ROWS = 500;
const SEED = 0x4b594321; // "KYC!"

const OUT = resolve(
  dirname(fileURLToPath(import.meta.url)),
  '../backend/screening-service/src/main/resources/watchlist/ofac-sdn-sample.csv',
);

/** Deterministic 32-bit PRNG so the generated file never churns between runs. */
function mulberry32(seed) {
  let a = seed >>> 0;
  return function next() {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

const rand = mulberry32(SEED);
const pick = (list) => list[Math.floor(rand() * list.length)];
const chance = (p) => rand() < p;

const ENTITY_PREFIX = [
  'Orion', 'Volkov', 'Caspian', 'Zarya', 'Meridian', 'Al-Faris', 'Nordstream', 'Transglobal',
  'Delta', 'Sirius', 'Vostok', 'Ferro', 'Andes', 'Sahara', 'Baltic', 'Emerald', 'Tundra',
  'Onyx', 'Titan', 'Vega', 'Karun', 'Zagros', 'Damask', 'Rakhine', 'Bolivar', 'Havana',
  'Minsk', 'Aksai', 'Pamir', 'Levant', 'Euphrates', 'Kolyma', 'Yenisei', 'Amur', 'Ural',
  'Bandar', 'Khatam', 'Sepid', 'Golden Triangle', 'Mandalay', 'Rangoon', 'Novoros',
  'Sevastopol', 'Kerch', 'Donbas', 'Rostov', 'Astrakhan', 'Grozny', 'Makhach', 'Bishkek',
];
const ENTITY_MIDDLE = [
  'Maritime', 'Petrochemical', 'Trading', 'Shipping', 'Metals', 'Aviation', 'Bank',
  'Holdings', 'Industries', 'Logistics', 'Energy', 'Chemicals', 'Marine', 'Engineering',
  'Technologies', 'Investments', 'Commodities', 'Mining', 'Electronics', 'Machinery',
  'Refining', 'Freight', 'Insurance', 'Capital', 'Resources', 'Precision Tools',
];
const ENTITY_SUFFIX = [
  'Limited', 'LLC', 'JSC', 'Company', 'Corporation', 'PLC', 'Group', 'S.A.', 'B.V.',
  'GmbH', 'Pte Ltd', 'Pvt Ltd', 'N.V.', 'Inc',
];

const GIVEN_NAMES = [
  'Dmitri', 'Sergei', 'Aleksandr', 'Nikolai', 'Yevgeny', 'Mikhail', 'Pavel', 'Igor',
  'Ruslan', 'Andrei', 'Farhad', 'Reza', 'Hossein', 'Mahmoud', 'Kamran', 'Javad',
  'Abdullah', 'Yusuf', 'Tariq', 'Bashar', 'Rami', 'Nabil', 'Kyaw', 'Thein', 'Min',
  'Soe', 'Hlaing', 'Kim', 'Ri', 'Pak', 'Choe', 'Han', 'Carlos', 'Nestor', 'Diosdado',
  'Hugo', 'Yulia', 'Marina', 'Elena', 'Natalia', 'Fatima', 'Layla', 'Zahra',
];
const PATRONYMICS = [
  'Semyonovich', 'Ivanovich', 'Petrovich', 'Viktorovich', 'Anatolyevich', 'Borisovich',
  'Nikolaevich', 'Vasilyevich', '', '', '', '',
];
const SURNAMES = [
  'Volkov', 'Sokolov', 'Petrov', 'Morozov', 'Kuznetsov', 'Lebedev', 'Novikov', 'Orlov',
  'Zaitsev', 'Medvedev', 'Rahimi', 'Ansari', 'Ghorbani', 'Tabatabai', 'Naderi',
  'Al-Hassan', 'Al-Masri', 'Haddad', 'Khoury', 'Nasser', 'Aung', 'Myint', 'Zaw',
  'Jong-Un', 'Yong-Chol', 'Song-Chol', 'Hyon', 'Rodriguez', 'Cabello', 'Maduro',
  'Fernandez', 'Ortega', 'Lukashenko', 'Makei', 'Karimov', 'Nazarov', 'Yusupova',
];

const PROGRAMS = [
  'UKRAINE-EO13662', 'RUSSIA-EO14024', 'IRAN-CON-ARMS-EO', 'DPRK3', 'DPRK4', 'SDGT',
  'SDNTK', 'CYBER2', 'VENEZUELA', 'SYRIA', 'BELARUS-EO14038', 'NPWMD', 'IFSR', 'TCO',
  'IRAQ2', 'LIBYA3', 'SOMALIA', 'YEMEN', 'BURMA-EO14014', 'GLOMAG',
];
const UN_PROGRAMS = ['UN-1718', 'UN-1267', 'UN-2140', 'UN-1988', 'UN-2206'];

const COUNTRIES = [
  'RU', 'IR', 'KP', 'SY', 'VE', 'CU', 'BY', 'MM', 'LY', 'SD', 'SO', 'YE', 'IQ', 'AF',
  'ZW', 'ML', 'CD', 'CN', 'AE', 'TR', 'HK', 'CY', 'PA',
];

const REMARK_TEMPLATES = [
  'Designated for operating in the {sector} sector of the {country} economy.',
  'Acting for or on behalf of a previously designated entity in {country}.',
  'Involved in the procurement of controlled goods routed through {country}.',
  'Provided material support to a designated shipping network.',
  'Owned or controlled, directly or indirectly, by a blocked person.',
  'Facilitated sanctions evasion using front companies registered in {country}.',
];
const SECTORS = ['defence', 'energy', 'financial services', 'metals and mining', 'shipping', 'technology'];

/** Remarks read as prose, so the country tag is expanded rather than left as a code. */
const COUNTRY_NAMES = {
  RU: 'the Russian Federation', IR: 'Iran', KP: 'the DPRK', SY: 'Syria', VE: 'Venezuela',
  CU: 'Cuba', BY: 'Belarus', MM: 'Myanmar', LY: 'Libya', SD: 'Sudan', SO: 'Somalia',
  YE: 'Yemen', IQ: 'Iraq', AF: 'Afghanistan', ZW: 'Zimbabwe', ML: 'Mali',
  CD: 'the Democratic Republic of the Congo', CN: 'China', AE: 'the United Arab Emirates',
  TR: 'Turkiye', HK: 'Hong Kong SAR', CY: 'Cyprus', PA: 'Panama',
};
const countryName = (code) => COUNTRY_NAMES[code] ?? code;

/** Rows the demo seed data relies on; regenerating must not move them. */
const PINNED = [
  {
    source_list: 'OFAC_SDN',
    source_uid: '900001',
    primary_name: 'Orion Maritime Logistics Limited',
    subject_type: 'ENTITY',
    aliases: ['Orion Maritime Logistics Ltd', 'OML Shipping', 'Orion Marine Logistics'],
    countries: ['RU', 'CY'],
    programs: ['UKRAINE-EO13662', 'RUSSIA-EO14024'],
    remarks: 'Designated for operating in the shipping sector of the Russian Federation economy.',
  },
  {
    source_list: 'OFAC_SDN',
    source_uid: '900002',
    primary_name: 'Volkov Petrochemical Trading LLC',
    subject_type: 'ENTITY',
    aliases: ['Volkov Petrochemicals', 'VPT Trading', 'Volkov Petrochemical Trading Company'],
    countries: ['RU', 'AE'],
    programs: ['RUSSIA-EO14024'],
    remarks: 'Facilitated sanctions evasion using front companies registered in the United Arab Emirates.',
  },
  {
    source_list: 'OFAC_SDN',
    source_uid: '900003',
    primary_name: 'Dmitri Semyonovich Volkov',
    subject_type: 'INDIVIDUAL',
    aliases: ['Dmitry Volkov', 'Dmitrii S. Volkov', 'D. S. Volkov'],
    countries: ['RU'],
    programs: ['RUSSIA-EO14024', 'GLOMAG'],
    remarks: 'Owned or controlled, directly or indirectly, by a blocked person.',
  },
  {
    source_list: 'UN_CONSOLIDATED',
    source_uid: 'UN-900004',
    primary_name: 'Zagros Precision Tools Company',
    subject_type: 'ENTITY',
    aliases: ['Zagros Precision Tools', 'ZPT Co'],
    countries: ['IR'],
    programs: ['UN-1267', 'NPWMD'],
    remarks: 'Involved in the procurement of controlled goods routed through Turkiye.',
  },
  {
    source_list: 'OFAC_SDN',
    source_uid: '900005',
    primary_name: 'Kyaw Min Aung',
    subject_type: 'INDIVIDUAL',
    aliases: ['Kyaw Min Aung', 'U Kyaw Min Aung'],
    countries: ['MM'],
    programs: ['BURMA-EO14014'],
    remarks: 'Provided material support to a designated shipping network.',
  },
];

/** Alias variants that exercise the normaliser: abbreviation, transliteration, typo. */
function entityAliases(name) {
  const aliases = [];
  const words = name.split(' ');
  if (chance(0.7) && words.length >= 3) {
    aliases.push(words.slice(0, words.length - 1).join(' '));
  }
  if (chance(0.5) && words.length >= 3) {
    aliases.push(words.slice(0, 3).map((w) => w[0]).join('') + ' ' + words[words.length - 2]);
  }
  if (chance(0.35)) {
    aliases.push(name.replace(/o/gi, '0').replace(/0/g, 'o').replace('ie', 'ei'));
  }
  return [...new Set(aliases.filter((a) => a && a !== name))];
}

function individualAliases(name) {
  const parts = name.split(' ').filter(Boolean);
  const aliases = [];
  if (parts.length >= 2) {
    aliases.push(`${parts[0]} ${parts[parts.length - 1]}`);
    if (chance(0.6)) {
      aliases.push(`${parts[parts.length - 1]}, ${parts[0]}`);
    }
    if (chance(0.4)) {
      aliases.push(`${parts[0][0]}. ${parts[parts.length - 1]}`);
    }
  }
  return [...new Set(aliases.filter((a) => a && a !== name))];
}

function makeEntity(uid) {
  const name = `${pick(ENTITY_PREFIX)} ${pick(ENTITY_MIDDLE)} ${pick(ENTITY_SUFFIX)}`;
  const isUn = chance(0.18);
  const country = pick(COUNTRIES);
  return {
    source_list: isUn ? 'UN_CONSOLIDATED' : 'OFAC_SDN',
    source_uid: isUn ? `UN-${uid}` : String(uid),
    primary_name: name,
    subject_type: 'ENTITY',
    aliases: entityAliases(name),
    countries: chance(0.4) ? [country, pick(COUNTRIES)] : [country],
    programs: isUn ? [pick(UN_PROGRAMS)] : chance(0.3) ? [pick(PROGRAMS), pick(PROGRAMS)] : [pick(PROGRAMS)],
    remarks: pick(REMARK_TEMPLATES).replace('{sector}', pick(SECTORS)).replace('{country}', countryName(country)),
  };
}

function makeIndividual(uid) {
  const patronymic = pick(PATRONYMICS);
  const name = [pick(GIVEN_NAMES), patronymic, pick(SURNAMES)].filter(Boolean).join(' ');
  const isUn = chance(0.15);
  const country = pick(COUNTRIES);
  return {
    source_list: isUn ? 'UN_CONSOLIDATED' : 'OFAC_SDN',
    source_uid: isUn ? `UN-${uid}` : String(uid),
    primary_name: name,
    subject_type: 'INDIVIDUAL',
    aliases: individualAliases(name),
    countries: [country],
    programs: isUn ? [pick(UN_PROGRAMS)] : [pick(PROGRAMS)],
    remarks: pick(REMARK_TEMPLATES).replace('{sector}', pick(SECTORS)).replace('{country}', countryName(country)),
  };
}

const rows = [...PINNED];
const seenNames = new Set(rows.map((r) => r.primary_name.toUpperCase()));
let uid = 910000;

while (rows.length < TARGET_ROWS) {
  const row = chance(0.55) ? makeEntity(uid) : makeIndividual(uid);
  uid += 1;
  if (seenNames.has(row.primary_name.toUpperCase())) {
    continue;
  }
  seenNames.add(row.primary_name.toUpperCase());
  rows.push(row);
}

const csvCell = (value) => (/[",\n]/.test(value) ? `"${value.replace(/"/g, '""')}"` : value);

const header = 'source_list,source_uid,primary_name,subject_type,aliases,countries,programs,remarks';
const body = rows
  .map((r) =>
    [
      r.source_list,
      r.source_uid,
      r.primary_name,
      r.subject_type,
      r.aliases.join('|'),
      r.countries.join('|'),
      r.programs.join('|'),
      r.remarks,
    ]
      .map(csvCell)
      .join(','),
  )
  .join('\n');

mkdirSync(dirname(OUT), { recursive: true });
writeFileSync(OUT, `${header}\n${body}\n`, 'utf8');
console.log(`Wrote ${rows.length} rows to ${OUT}`);
