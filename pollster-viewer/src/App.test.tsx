import { act, fireEvent, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import named from './fixtures/named.json';
import anonymous from './fixtures/anonymous.json';
import { App } from './App';
import type { LoadResult } from './fetchSnapshot';
import type { Snapshot } from './snapshot';
import { parsedFixture } from './test-fixtures';

function ok(raw: unknown): LoadResult {
  return { state: 'ok', snapshot: parsedFixture(raw), raw, source: null };
}

// A snapshot that bypassed parseSnapshot: the distribution has no object to read.
function brokenSnapshot(): LoadResult {
  const parsed = parsedFixture(named);
  const snapshot = {
    ...parsed,
    questions: [{ ...parsed.questions[1], selectionsPerRespondent: null }],
  } as unknown as Snapshot;
  return { state: 'ok', snapshot, raw: named, source: null };
}

async function renderApp(result: LoadResult) {
  render(<App load={() => Promise.resolve(result)} />);
  // The first paint is the loading state; wait for the result.
  await screen.findByRole('banner').catch(() => screen.findByRole('alert'));
}

function questionSection(title: string): HTMLElement {
  const heading = screen.getByRole('heading', { name: title });
  const section = heading.closest('section');
  if (!section) throw new Error('no section for ' + title);
  return section;
}

describe('App', () => {
  it('renders survey name, description and participants', async () => {
    await renderApp(ok(named));
    expect(screen.getByRole('heading', { level: 1, name: 'City Priorities 2026' })).toBeInTheDocument();
    expect(screen.getByText(/Help shape what the city builds next/)).toBeInTheDocument();
    const tile = screen.getByText('Participants').closest('div');
    expect(tile).toHaveTextContent('52');
  });

  it('shows Anonymous badge only for anonymous fixture', async () => {
    const { unmount } = render(<App load={() => Promise.resolve(ok(anonymous))} />);
    expect(await screen.findByText('Anonymous survey')).toBeInTheDocument();
    unmount();
    await renderApp(ok(named));
    expect(screen.queryByText('Anonymous survey')).not.toBeInTheDocument();
  });

  it('never shows or matches player names from an anonymous paste that carries them', async () => {
    // A hand-made or older paste may still name players; the page must not reveal them.
    const leaky = {
      ...anonymous,
      questions: anonymous.questions.map((q) =>
        q.answers ? { ...q, answers: q.answers.map((a) => ({ ...a, player: 'Alex' })) } : q,
      ),
    };
    await renderApp(ok(leaky));
    expect(document.body.textContent).not.toContain('Alex');
    const search = screen.getAllByRole('searchbox')[0];
    await userEvent.setup().type(search, 'Alex');
    expect(within(search.closest('section') as HTMLElement).queryAllByRole('listitem')).toHaveLength(0);
  });

  it('sorts options by votes and shows percent', async () => {
    await renderApp(ok(named));
    const section = questionSection('Which tree should be the city symbol?');
    const items = within(section).getAllByRole('listitem');
    expect(items).toHaveLength(12);
    // Dogwood has the most votes (11 of 52), Larch the fewest (0).
    expect(items[0]).toHaveTextContent('Dogwood');
    expect(items[0]).toHaveTextContent('11');
    expect(items[0]).toHaveTextContent('21%');
    expect(items[1]).toHaveTextContent('Birch');
    expect(items[11]).toHaveTextContent('Larch');
  });

  it('uses answered respondents as the percent base for skippable questions', async () => {
    await renderApp(ok(named));
    const section = questionSection('How do you rate the market? (optional)');
    // 24 of the 43 who answered.
    expect(within(section).getAllByRole('listitem')[0]).toHaveTextContent('56%');
    expect(section).toHaveTextContent('9 skipped');
  });

  it('shows the selections distribution for multiple choice', async () => {
    await renderApp(ok(named));
    const section = questionSection('Which issues matter most? Pick up to three.');
    expect(within(section).getByText('Selections per respondent')).toBeInTheDocument();
    expect(within(section).getByText('2 selections')).toBeInTheDocument();
  });

  it('shows "Shown to 30 of 52" for a conditional question', async () => {
    await renderApp(ok(named));
    const section = questionSection('Anything else you want the council to know?');
    expect(within(section).getByText(/Shown to 30 of 52/)).toBeInTheDocument();
  });

  it('text search filters answers', async () => {
    const user = userEvent.setup();
    await renderApp(ok(named));
    const section = questionSection('Anything else you want the council to know?');
    await user.type(within(section).getByRole('searchbox'), 'tram');
    const items = within(section).getAllByRole('listitem');
    expect(items).toHaveLength(1);
    expect(items[0]).toHaveTextContent('A tram line would be great');
  });

  it('text answers paginate at 20', async () => {
    const user = userEvent.setup();
    await renderApp(ok(named));
    const section = questionSection('Anything else you want the council to know?');
    expect(within(section).getAllByRole('listitem')).toHaveLength(20);
    expect(within(section).getByText('Page 1 of 2')).toBeInTheDocument();
    await user.click(within(section).getByRole('button', { name: 'Next' }));
    expect(within(section).getAllByRole('listitem')).toHaveLength(8);
    expect(within(section).getByText('Page 2 of 2')).toBeInTheDocument();
  });

  it('shows player names for named surveys only', async () => {
    const { unmount } = render(<App load={() => Promise.resolve(ok(named))} />);
    await screen.findByRole('banner');
    expect(screen.getAllByText('Alex').length).toBeGreaterThan(0);
    unmount();
    render(<App load={() => Promise.resolve(ok(anonymous))} />);
    await screen.findByRole('banner');
    expect(screen.queryByText('Alex')).not.toBeInTheDocument();
  });

  it('renders error screens for no-key, not-found and unsupported-format', async () => {
    const { unmount: u1 } = render(<App load={() => Promise.resolve({ state: 'no-key' })} />);
    expect(await screen.findByRole('alert')).toHaveTextContent(/no report key/i);
    u1();
    const { unmount: u2 } = render(<App load={() => Promise.resolve({ state: 'not-found' })} />);
    expect(await screen.findByRole('alert')).toHaveTextContent(/could not be found/i);
    u2();
    render(<App load={() => Promise.resolve({ state: 'unsupported-format', format: 2 })} />);
    expect(await screen.findByRole('alert')).toHaveTextContent(/updating the viewer/i);
  });

  it('renders network and malformed error screens', async () => {
    const { unmount } = render(
      <App load={() => Promise.resolve({ state: 'network', message: 'offline' })} />,
    );
    expect(await screen.findByRole('alert')).toHaveTextContent('offline');
    unmount();
    render(<App load={() => Promise.resolve({ state: 'malformed' })} />);
    expect(await screen.findByRole('alert')).toHaveTextContent(/not a valid/i);
  });

  it('text answers render markup literally', async () => {
    const questions: unknown[] = [...named.questions];
    questions[2] = { ...named.questions[2], answers: [{ text: '<b>x</b>', player: null }] };
    const raw = { ...named, questions };
    await renderApp(ok(raw));
    const section = questionSection('Anything else you want the council to know?');
    expect(within(section).getByText('<b>x</b>')).toBeInTheDocument();
    expect(section.querySelector('b')).toBeNull();
  });

  it('download button offers the raw JSON', async () => {
    const user = userEvent.setup();
    let blob: Blob | undefined;
    URL.createObjectURL = vi.fn((b: Blob | MediaSource) => {
      blob = b as Blob;
      return 'blob:test';
    });
    URL.revokeObjectURL = vi.fn();
    const clicked = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});

    await renderApp(ok(named));
    await user.click(screen.getByRole('button', { name: 'Download JSON' }));

    expect(clicked).toHaveBeenCalled();
    expect(blob).toBeDefined();
    // jsdom's Blob has no text(), so read it through FileReader.
    const text = await new Promise<string>((resolve) => {
      const reader = new FileReader();
      reader.onload = () => resolve(String(reader.result));
      reader.readAsText(blob!);
    });
    expect(JSON.parse(text)).toEqual(named);
    clicked.mockRestore();
  });

  it('theme toggle remembers the choice', async () => {
    const user = userEvent.setup();
    await renderApp(ok(named));
    await user.click(screen.getByRole('button', { name: /switch to dark theme/i }));
    expect(document.documentElement.dataset.theme).toBe('dark');
    expect(localStorage.getItem('pollster-theme')).toBe('dark');
  });
});

describe('App resilience', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.useRealTimers();
  });

  it('shows the unreadable-report screen when rendering the report throws', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {});
    render(<App load={() => Promise.resolve(brokenSnapshot())} />);
    expect(await screen.findByRole('alert')).toHaveTextContent(/not a valid/i);
  });

  it('shows the network screen when load rejects', async () => {
    render(<App load={() => Promise.reject(new Error('boom'))} />);
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Could not load the report');
    expect(alert).toHaveTextContent('boom');
  });

  it('reloads the report when only the fragment changes', async () => {
    const load = vi
      .fn<() => Promise<LoadResult>>()
      .mockResolvedValueOnce(ok(named))
      .mockResolvedValueOnce(ok(anonymous));
    render(<App load={load} />);
    expect(await screen.findByRole('heading', { level: 1 })).toHaveTextContent('City Priorities 2026');
    window.dispatchEvent(new HashChangeEvent('hashchange'));
    expect(
      await screen.findByRole('heading', { level: 1, name: 'City Priorities (anonymous)' }),
    ).toBeInTheDocument();
    expect(load).toHaveBeenCalledTimes(2);
  });

  it('ignores an earlier load that resolves after a newer one', async () => {
    let resolveFirst!: (r: LoadResult) => void;
    const load = vi
      .fn<() => Promise<LoadResult>>()
      .mockReturnValueOnce(new Promise((r) => (resolveFirst = r)))
      .mockResolvedValueOnce(ok(anonymous));
    render(<App load={load} />);
    window.dispatchEvent(new HashChangeEvent('hashchange'));
    await screen.findByRole('heading', { level: 1, name: 'City Priorities (anonymous)' });
    await act(async () => resolveFirst(ok(named)));
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('City Priorities (anonymous)');
  });

  it('aborts the superseded load when the fragment changes', async () => {
    const signals: AbortSignal[] = [];
    const load = vi.fn((signal: AbortSignal) => {
      signals.push(signal);
      return signals.length === 1 ? new Promise<LoadResult>(() => {}) : Promise.resolve(ok(anonymous));
    });
    render(<App load={load} />);
    window.dispatchEvent(new HashChangeEvent('hashchange'));
    await screen.findByRole('heading', { level: 1, name: 'City Priorities (anonymous)' });
    expect(signals[0].aborted).toBe(true);
    expect(signals[1].aborted).toBe(false);
  });

  it('aborts the running load on unmount', async () => {
    let signal!: AbortSignal;
    const { unmount } = render(
      <App
        load={(s) => {
          signal = s;
          return new Promise<LoadResult>(() => {});
        }}
      />,
    );
    unmount();
    expect(signal.aborted).toBe(true);
  });

  it('recovers from the error screen when the fragment changes to a good report', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {});
    const load = vi
      .fn<() => Promise<LoadResult>>()
      .mockResolvedValueOnce(brokenSnapshot())
      .mockResolvedValueOnce(ok(anonymous));
    render(<App load={load} />);
    await screen.findByRole('alert');
    window.dispatchEvent(new HashChangeEvent('hashchange'));
    expect(
      await screen.findByRole('heading', { level: 1, name: 'City Priorities (anonymous)' }),
    ).toBeInTheDocument();
  });

  it('stops listening for fragment changes after unmount', async () => {
    const load = vi.fn<() => Promise<LoadResult>>().mockResolvedValue(ok(named));
    const { unmount } = render(<App load={load} />);
    await screen.findByRole('banner');
    unmount();
    window.dispatchEvent(new HashChangeEvent('hashchange'));
    expect(load).toHaveBeenCalledTimes(1);
  });
});

describe('Download JSON file name', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.useRealTimers();
  });

  async function downloadNameFor(id: unknown): Promise<string> {
    let name = '';
    URL.createObjectURL = vi.fn(() => 'blob:test');
    URL.revokeObjectURL = vi.fn();
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (
      this: HTMLAnchorElement,
    ) {
      name = this.download;
    });
    const raw = { ...named, survey: { ...named.survey, id } };
    const { unmount } = render(<App load={() => Promise.resolve(ok(raw))} />);
    fireEvent.click(await screen.findByRole('button', { name: 'Download JSON' }));
    unmount();
    return name;
  }

  it.each([
    ['tree-poll', 'tree-poll.json'],
    ['City Poll 2026', 'City_Poll_2026.json'],
    ['../../etc/passwd', '_.._etc_passwd.json'],
    ['a\\b:c*?"<>|', 'a_b_c______.json'],
    ['', 'pollster-report.json'],
    ['...', 'pollster-report.json'],
    ['x'.repeat(200), 'x'.repeat(64) + '.json'],
  ])('names the file for survey id %j as %j', async (id, expected) => {
    expect(await downloadNameFor(id)).toBe(expected);
  });

  it('revokes the object URL after a short delay, not synchronously', async () => {
    URL.createObjectURL = vi.fn(() => 'blob:test');
    const revoke = vi.fn();
    URL.revokeObjectURL = revoke;
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
    render(<App load={() => Promise.resolve(ok(named))} />);
    const button = await screen.findByRole('button', { name: 'Download JSON' });
    vi.useFakeTimers();
    // Installed here so a timer left by an earlier test cannot call it first.
    URL.revokeObjectURL = revoke;
    fireEvent.click(button);
    expect(revoke).not.toHaveBeenCalled();
    vi.advanceTimersByTime(10_000);
    expect(revoke).toHaveBeenCalledWith('blob:test');
  });
});

describe('App rendering', () => {
  it('shows the loading state before the load resolves', async () => {
    let resolve!: (r: LoadResult) => void;
    render(<App load={() => new Promise((r) => (resolve = r))} />);
    expect(screen.getByRole('status')).toHaveTextContent('Loading report...');
    await act(async () => resolve(ok(named)));
    expect(screen.queryByRole('status')).not.toBeInTheDocument();
  });

  it('renders a report with no questions', async () => {
    await renderApp(ok({ ...named, questions: [] }));
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('City Priorities 2026');
    expect(screen.queryAllByRole('heading', { level: 2 })).toHaveLength(0);
  });

  it('renders a report where nobody responded without NaN', async () => {
    const raw = JSON.parse(JSON.stringify(named));
    raw.totals = { participants: 0, averageSeconds: 0 };
    for (const q of raw.questions) {
      q.shownTo = 0;
      q.skipped = 0;
      for (const o of q.options ?? []) o.votes = 0;
      if (q.answers) q.answers = [];
      if (q.selectionsPerRespondent) q.selectionsPerRespondent = {};
    }
    await renderApp(ok(raw));
    expect(document.body.textContent).not.toMatch(/NaN|Infinity/);
    expect(screen.getByText('0s')).toBeInTheDocument();
  });

  it('describes the format in the newer-format screen', async () => {
    render(<App load={() => Promise.resolve({ state: 'unsupported-format', format: 7 })} />);
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Newer report format');
    expect(alert).toHaveTextContent('format 7');
  });
});
