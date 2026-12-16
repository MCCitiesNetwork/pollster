import named from './fixtures/named.json';
import { loadFromLocation, TIMEOUT_MS, type LoadResult } from './fetchSnapshot';

function loc(hash: string, search = ''): Location {
  return { hash, search } as Location;
}

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status });
}

describe('loadFromLocation', () => {
  it('returns no-key when the fragment is empty', async () => {
    const fetchFn = vi.fn();
    expect(await loadFromLocation(loc(''), fetchFn)).toEqual({ state: 'no-key' });
    expect(await loadFromLocation(loc('#'), fetchFn)).toEqual({ state: 'no-key' });
    expect(fetchFn).not.toHaveBeenCalled();
  });

  it('returns ok with the snapshot for a valid paste', async () => {
    const fetchFn = vi.fn().mockResolvedValue(jsonResponse(named));
    const result = await loadFromLocation(loc('#abc123'), fetchFn);
    expect(result.state).toBe('ok');
    expect(fetchFn.mock.calls[0][0]).toBe('https://api.pastes.dev/abc123');
  });

  it('returns not-found on 404', async () => {
    const fetchFn = vi.fn().mockResolvedValue(new Response('', { status: 404 }));
    expect(await loadFromLocation(loc('#abc'), fetchFn)).toEqual({ state: 'not-found' });
  });

  it('returns network when fetch throws', async () => {
    const fetchFn = vi.fn().mockRejectedValue(new Error('offline'));
    expect(await loadFromLocation(loc('#abc'), fetchFn)).toEqual({
      state: 'network',
      message: 'offline',
    });
  });

  it('returns network for other non-2xx statuses', async () => {
    const fetchFn = vi.fn().mockResolvedValue(new Response('', { status: 500 }));
    const result = await loadFromLocation(loc('#abc'), fetchFn);
    expect(result.state).toBe('network');
  });

  it('uses the paste query parameter instead of the default base', async () => {
    const fetchFn = vi.fn().mockResolvedValue(jsonResponse(named));
    await loadFromLocation(loc('#abc', '?paste=https://paste.example.com/'), fetchFn);
    expect(fetchFn.mock.calls[0][0]).toBe('https://paste.example.com/abc');
  });

  it('returns unsupported-format for a newer format', async () => {
    const fetchFn = vi.fn().mockResolvedValue(jsonResponse({ ...named, format: 2 }));
    expect(await loadFromLocation(loc('#abc'), fetchFn)).toEqual({
      state: 'unsupported-format',
      format: 2,
    });
  });

  it('returns malformed for invalid JSON', async () => {
    const fetchFn = vi.fn().mockResolvedValue(new Response('not json', { status: 200 }));
    expect(await loadFromLocation(loc('#abc'), fetchFn)).toEqual({ state: 'malformed' });
  });
});

describe('loadFromLocation key validation', () => {
  it('trims whitespace around the key', async () => {
    const fetchFn = vi.fn().mockResolvedValue(jsonResponse(named));
    await loadFromLocation(loc('#  abc  '), fetchFn);
    expect(fetchFn.mock.calls[0][0]).toBe('https://api.pastes.dev/abc');
  });

  it.each(['#.', '#..', '#a/b', '#a%2Fb', '#a?b', '#a b', '#%2E%2E', '#é'])(
    'returns not-found for %j without fetching',
    async (hash) => {
      const fetchFn = vi.fn();
      expect(await loadFromLocation(loc(hash), fetchFn)).toEqual({ state: 'not-found' });
      expect(fetchFn).not.toHaveBeenCalled();
    },
  );

  it('returns no-key for a whitespace-only fragment', async () => {
    const fetchFn = vi.fn();
    expect(await loadFromLocation(loc('#   '), fetchFn)).toEqual({ state: 'no-key' });
    expect(fetchFn).not.toHaveBeenCalled();
  });
});

describe('loadFromLocation timeout', () => {
  afterEach(() => {
    vi.useRealTimers();
  });

  // A fetch that only settles when its signal aborts, like a stalled connection.
  function stalledFetch(): typeof fetch {
    return vi.fn(
      (_url: RequestInfo | URL, init?: RequestInit) =>
        new Promise<Response>((_resolve, reject) => {
          init?.signal?.addEventListener('abort', () =>
            reject(new DOMException('The operation was aborted.', 'AbortError')),
          );
        }),
    ) as unknown as typeof fetch;
  }

  async function settleAfter(promise: Promise<LoadResult>, ms: number) {
    let settled: LoadResult | undefined;
    void promise.then((r) => (settled = r));
    await vi.advanceTimersByTimeAsync(ms);
    return settled;
  }

  it('gives up with a network timeout when the paste service does not answer', async () => {
    vi.useFakeTimers();
    const fetchFn = stalledFetch();
    const result = loadFromLocation(loc('#abc'), fetchFn);
    expect(await settleAfter(result, TIMEOUT_MS - 1)).toBeUndefined();
    expect(await settleAfter(result, 1)).toEqual({
      state: 'network',
      message: expect.stringMatching(/did not answer within 15 seconds/),
    });
  });

  it('aborts the request when the caller aborts the load', async () => {
    const fetchFn = stalledFetch();
    const caller = new AbortController();
    const result = loadFromLocation(loc('#abc'), fetchFn, caller.signal);
    caller.abort();
    const init = vi.mocked(fetchFn).mock.calls[0][1];
    expect(init?.signal?.aborted).toBe(true);
    expect((await result).state).toBe('network');
  });

  it('does not start a request for a load aborted before it began', async () => {
    const fetchFn = stalledFetch();
    const caller = new AbortController();
    caller.abort();
    const result = await loadFromLocation(loc('#abc'), fetchFn, caller.signal);
    expect(fetchFn).not.toHaveBeenCalled();
    expect(result.state).toBe('network');
  });

  it('aborts the request when it times out', async () => {
    vi.useFakeTimers();
    const fetchFn = stalledFetch();
    void loadFromLocation(loc('#abc'), fetchFn);
    await vi.advanceTimersByTimeAsync(TIMEOUT_MS);
    const init = vi.mocked(fetchFn).mock.calls[0][1];
    expect(init?.signal?.aborted).toBe(true);
  });

  it('times out when the body never finishes arriving', async () => {
    vi.useFakeTimers();
    const body = new ReadableStream({ start() {} });
    const fetchFn = vi.fn().mockResolvedValue(new Response(body, { status: 200 }));
    const result = loadFromLocation(loc('#abc'), fetchFn);
    expect(await settleAfter(result, TIMEOUT_MS)).toEqual({
      state: 'network',
      message: expect.stringMatching(/did not answer/),
    });
  });

  it('does not time out a load that finished in time', async () => {
    vi.useFakeTimers();
    const fetchFn = vi.fn().mockResolvedValue(jsonResponse(named));
    const result = loadFromLocation(loc('#abc'), fetchFn);
    const settled = await settleAfter(result, TIMEOUT_MS * 2);
    expect(settled?.state).toBe('ok');
  });
});

describe('loadFromLocation paste base', () => {
  afterEach(() => {
    vi.unstubAllEnvs();
  });

  it('falls back to VITE_PASTE_URL when there is no ?paste=', async () => {
    vi.stubEnv('VITE_PASTE_URL', 'https://env.example.com');
    const fetchFn = vi.fn().mockResolvedValue(jsonResponse(named));
    await loadFromLocation(loc('#abc'), fetchFn);
    expect(fetchFn.mock.calls[0][0]).toBe('https://env.example.com/abc');
  });

  it('prefers ?paste= over VITE_PASTE_URL', async () => {
    vi.stubEnv('VITE_PASTE_URL', 'https://env.example.com');
    const fetchFn = vi.fn().mockResolvedValue(jsonResponse(named));
    await loadFromLocation(loc('#abc', '?paste=https://q.example.com'), fetchFn);
    expect(fetchFn.mock.calls[0][0]).toBe('https://q.example.com/abc');
  });

  it('uses the default base for an empty ?paste=', async () => {
    vi.stubEnv('VITE_PASTE_URL', '');
    const fetchFn = vi.fn().mockResolvedValue(jsonResponse(named));
    await loadFromLocation(loc('#abc', '?paste='), fetchFn);
    expect(fetchFn.mock.calls[0][0]).toBe('https://api.pastes.dev/abc');
  });

  it('trims several trailing slashes from the base', async () => {
    const fetchFn = vi.fn().mockResolvedValue(jsonResponse(named));
    await loadFromLocation(loc('#abc', '?paste=https://paste.example.com///'), fetchFn);
    expect(fetchFn.mock.calls[0][0]).toBe('https://paste.example.com/abc');
  });
});

describe('loadFromLocation responses', () => {
  it.each([403, 410, 502, 503])('returns network for status %i', async (status) => {
    const fetchFn = vi.fn().mockResolvedValue(new Response('', { status }));
    expect(await loadFromLocation(loc('#abc'), fetchFn)).toEqual({
      state: 'network',
      message: `Paste service answered ${status}`,
    });
  });

  it.each([null, [], 'text', 1])('returns malformed for a 200 body of %j', async (body) => {
    const fetchFn = vi.fn().mockResolvedValue(jsonResponse(body));
    expect(await loadFromLocation(loc('#abc'), fetchFn)).toEqual({ state: 'malformed' });
  });

  it('returns malformed for format 0 rather than unsupported-format', async () => {
    const fetchFn = vi.fn().mockResolvedValue(jsonResponse({ ...named, format: 0 }));
    expect(await loadFromLocation(loc('#abc'), fetchFn)).toEqual({ state: 'malformed' });
  });

  it('keeps unknown fields in raw for Download JSON', async () => {
    const body = { ...named, extra: { kept: true } };
    const fetchFn = vi.fn().mockResolvedValue(jsonResponse(body));
    const result = await loadFromLocation(loc('#abc'), fetchFn);
    expect(result.state === 'ok' && result.raw).toEqual(body);
  });

  it('reports a non-Error rejection as text', async () => {
    const fetchFn = vi.fn().mockRejectedValue('nope');
    expect(await loadFromLocation(loc('#abc'), fetchFn)).toEqual({
      state: 'network',
      message: 'nope',
    });
  });
});

describe('loadFromLocation paste source', () => {
  afterEach(() => {
    vi.unstubAllEnvs();
  });

  it('names no source for the default paste service', async () => {
    vi.stubEnv('VITE_PASTE_URL', '');
    const fetchFn = vi.fn().mockResolvedValue(jsonResponse(named));
    const result = await loadFromLocation(loc('#abc'), fetchFn);
    expect(result).toMatchObject({ state: 'ok', source: null });
  });

  it('names no source for the paste service this viewer was built for', async () => {
    vi.stubEnv('VITE_PASTE_URL', 'https://env.example.com');
    const fetchFn = vi.fn().mockResolvedValue(jsonResponse(named));
    const result = await loadFromLocation(loc('#abc'), fetchFn);
    expect(result).toMatchObject({ state: 'ok', source: null });
  });

  it('names the host when ?paste= points somewhere else, so a made-up report is visible as such', async () => {
    const fetchFn = vi.fn().mockResolvedValue(jsonResponse(named));
    const result = await loadFromLocation(loc('#abc', '?paste=https://paste.example.com/api'), fetchFn);
    expect(result).toMatchObject({ state: 'ok', source: 'paste.example.com' });
  });

  it('names no source when ?paste= is the default service written out', async () => {
    vi.stubEnv('VITE_PASTE_URL', '');
    const fetchFn = vi.fn().mockResolvedValue(jsonResponse(named));
    const result = await loadFromLocation(loc('#abc', '?paste=https://api.pastes.dev/'), fetchFn);
    expect(result).toMatchObject({ state: 'ok', source: null });
  });

  it.each(['javascript:alert(1)', 'ftp://files.example.com', 'not a url', '//paste.example.com'])(
    'refuses ?paste=%s without fetching',
    async (paste) => {
      const fetchFn = vi.fn();
      const result = await loadFromLocation(loc('#abc', `?paste=${encodeURIComponent(paste)}`), fetchFn);
      expect(result.state).toBe('network');
      expect(fetchFn).not.toHaveBeenCalled();
    },
  );
});
