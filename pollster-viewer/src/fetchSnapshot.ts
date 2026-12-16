import { parseSnapshot, type Snapshot } from './snapshot';

export type LoadResult =
  // raw is the parsed JSON as fetched, kept so Download JSON offers it unchanged.
  // source is the paste service's host when the link chose one other than this viewer's own, so
  // the page can say where the data came from; null for the usual service.
  | { state: 'ok'; snapshot: Snapshot; raw: unknown; source: string | null }
  | { state: 'no-key' }
  | { state: 'not-found' }
  | { state: 'network'; message: string }
  | { state: 'unsupported-format'; format: number }
  | { state: 'malformed' };

const DEFAULT_PASTE_URL = 'https://api.pastes.dev';

function trim(url: string): string {
  return url.replace(/\/+$/, '');
}

interface PasteBase {
  base: string;
  source: string | null;
}

/** Where to fetch from. Null when ?paste= is not an http(s) address. */
function pasteBase(search: string): PasteBase | null {
  const usual = trim(import.meta.env.VITE_PASTE_URL || DEFAULT_PASTE_URL);
  const override = new URLSearchParams(search).get('paste');
  if (!override) return { base: usual, source: null };
  let url: URL;
  try {
    url = new URL(override);
  } catch {
    return null;
  }
  if (url.protocol !== 'https:' && url.protocol !== 'http:') return null;
  const base = trim(override);
  return { base, source: base === usual || base === DEFAULT_PASTE_URL ? null : url.host };
}

// Paste keys are short tokens. Anything else (".", "..", "/", "%2F") could walk the
// URL path to a different resource, so it is refused before any request.
const KEY_PATTERN = /^[A-Za-z0-9_-]+$/;

export const TIMEOUT_MS = 15_000;
const CANCELLED = 'the load was cancelled';

export function describeError(e: unknown): string {
  return e instanceof Error ? e.message : String(e);
}

/**
 * Loads the report the location names. Aborting `signal` cancels the request, for a load a
 * newer one has replaced; the result is then a network failure nobody shows.
 */
export async function loadFromLocation(
  loc: Pick<Location, 'hash' | 'search'>,
  fetchFn: typeof fetch = (input, init) => fetch(input, init),
  signal?: AbortSignal,
): Promise<LoadResult> {
  const key = loc.hash.replace(/^#/, '').trim();
  if (!key) return { state: 'no-key' };
  if (!KEY_PATTERN.test(key)) return { state: 'not-found' };

  const paste = pasteBase(loc.search);
  if (!paste) return { state: 'network', message: 'the link names a paste service that is not a web address' };
  const url = `${paste.base}/${key}`;

  if (signal?.aborted) return { state: 'network', message: CANCELLED };
  // The race also covers a fetchFn or body read that ignores the abort signal.
  const controller = new AbortController();
  const cancel = () => controller.abort();
  signal?.addEventListener('abort', cancel, { once: true });
  let timer: ReturnType<typeof setTimeout> | undefined;
  const timeout = new Promise<LoadResult>((resolve) => {
    timer = setTimeout(() => {
      controller.abort();
      resolve({
        state: 'network',
        message: `the paste service did not answer within ${TIMEOUT_MS / 1000} seconds`,
      });
    }, TIMEOUT_MS);
  });
  try {
    return await Promise.race([fetchAndParse(url, paste.source, fetchFn, controller.signal), timeout]);
  } finally {
    clearTimeout(timer);
    signal?.removeEventListener('abort', cancel);
  }
}

async function fetchAndParse(
  url: string,
  source: string | null,
  fetchFn: typeof fetch,
  signal: AbortSignal,
): Promise<LoadResult> {
  let response: Response;
  try {
    response = await fetchFn(url, { signal });
  } catch (e) {
    return { state: 'network', message: describeError(e) };
  }
  if (response.status === 404) return { state: 'not-found' };
  if (!response.ok) return { state: 'network', message: `Paste service answered ${response.status}` };

  let raw: unknown;
  try {
    raw = await response.json();
  } catch {
    return { state: 'malformed' };
  }

  const parsed = parseSnapshot(raw);
  if (parsed.ok) return { state: 'ok', snapshot: parsed.snapshot, raw, source };
  if (parsed.error === 'unsupported-format') {
    return { state: 'unsupported-format', format: parsed.format };
  }
  return { state: 'malformed' };
}
