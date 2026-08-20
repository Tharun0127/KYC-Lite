#!/usr/bin/env node
/**
 * Validates every fenced ```mermaid block in the project's markdown.
 *
 *   node scripts/check-mermaid.mjs                 # checks the usual files
 *   node scripts/check-mermaid.mjs path/to/file.md # or specific ones
 *
 * A broken diagram does not fail any build or show up in review — GitHub simply
 * renders a parse error where the architecture diagram should be, and nobody
 * notices until a reader mentions it. This runs Mermaid's own parser under
 * jsdom, so it rejects exactly what GitHub's renderer would rather than
 * approximating it with a regex.
 *
 * Needs `mermaid` and `jsdom`, which are frontend devDependencies:
 *
 *   cd frontend && npm ci
 *   cd .. && node scripts/check-mermaid.mjs
 *
 * The commonest cause of a failure is punctuation that the grammar treats as
 * syntax: a semicolon inside a sequence-diagram note ends the statement, so the
 * rest of the line becomes an unexpected token.
 */
import { readFileSync, existsSync } from 'node:fs';
import { createRequire } from 'node:module';
import { resolve, dirname, relative } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const projectRoot = resolve(dirname(fileURLToPath(import.meta.url)), '..');

/**
 * Resolves a package from the frontend workspace.
 *
 * The script lives at the repository root because it checks repository-wide
 * documentation, but `mermaid` and `jsdom` are frontend devDependencies. ESM
 * resolves imports relative to the importing *file*, not the working directory,
 * so a bare `import 'mermaid'` here would look for a node_modules tree at the
 * root that deliberately does not exist.
 */
const requireFromFrontend = createRequire(resolve(projectRoot, 'frontend/package.json'));

async function importFromFrontend(specifier) {
  try {
    return await import(pathToFileURL(requireFromFrontend.resolve(specifier)).href);
  } catch (error) {
    if (error?.code === 'MODULE_NOT_FOUND') {
      throw new Error(
        `${specifier} is not installed. Run 'npm ci' in frontend/ first.`,
      );
    }
    throw error;
  }
}

const DEFAULT_FILES = [
  'README.md',
  'CONTRIBUTING.md',
  'docs/architecture.md',
  'k8s/README.md',
];

async function loadMermaid() {
  const { JSDOM } = await importFromFrontend('jsdom');

  const dom = new JSDOM('<!doctype html><html><body></body></html>', {
    pretendToBeVisual: true,
    url: 'http://localhost/',
  });

  // Mermaid expects a browser. Everything below is the minimum surface its
  // parser touches before it would start laying anything out.
  globalThis.window = dom.window;
  globalThis.document = dom.window.document;
  globalThis.HTMLElement = dom.window.HTMLElement;
  globalThis.SVGElement = dom.window.SVGElement;
  globalThis.Element = dom.window.Element;
  globalThis.Node = dom.window.Node;
  globalThis.getComputedStyle = dom.window.getComputedStyle;
  globalThis.requestAnimationFrame = (callback) => setTimeout(callback, 0);
  try {
    // Node 21 and later define navigator as a getter-only global.
    Object.defineProperty(globalThis, 'navigator', {
      value: dom.window.navigator,
      configurable: true,
    });
  } catch {
    // Already present and good enough.
  }

  const { default: mermaid } = await importFromFrontend('mermaid');
  mermaid.initialize({ startOnLoad: false, securityLevel: 'loose' });
  return mermaid;
}

/** Every fenced mermaid block in a markdown file, with the line it starts on. */
function extractDiagrams(markdown) {
  const diagrams = [];
  const lines = markdown.split(/\r?\n/);

  let open = false;
  let startLine = 0;
  let buffer = [];

  for (let i = 0; i < lines.length; i += 1) {
    const line = lines[i];
    if (!open && /^\s*```mermaid\s*$/.test(line)) {
      open = true;
      startLine = i + 2;
      buffer = [];
    } else if (open && /^\s*```\s*$/.test(line)) {
      open = false;
      diagrams.push({ startLine, source: buffer.join('\n') });
    } else if (open) {
      buffer.push(line);
    }
  }

  if (open) {
    throw new Error(`Unclosed mermaid block starting at line ${startLine - 1}`);
  }
  return diagrams;
}

async function main() {
  const requested = process.argv.slice(2);
  const files = (requested.length > 0 ? requested : DEFAULT_FILES)
    .map((file) => resolve(projectRoot, file))
    .filter((file) => {
      if (existsSync(file)) {
        return true;
      }
      console.warn(`  skip  ${relative(projectRoot, file)} (not found)`);
      return false;
    });

  const mermaid = await loadMermaid();

  let checked = 0;
  let failed = 0;

  for (const file of files) {
    const label = relative(projectRoot, file).replace(/\\/g, '/');
    for (const { startLine, source } of extractDiagrams(readFileSync(file, 'utf8'))) {
      checked += 1;
      const kind = source.trim().split(/\s/)[0] ?? 'unknown';
      try {
        await mermaid.parse(source);
        console.log(`  ok    ${label}:${startLine}  ${kind}`);
      } catch (error) {
        failed += 1;
        const message = String(error?.message ?? error);
        console.error(`  FAIL  ${label}:${startLine}  ${kind}`);
        console.error(message.split('\n').map((line) => `        ${line}`).join('\n'));
      }
    }
  }

  console.log(`\n${checked} diagram(s) checked, ${failed} failed.`);
  process.exit(failed === 0 ? 0 : 1);
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});
