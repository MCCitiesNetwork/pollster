import named from './fixtures/named.json';
import anonymous from './fixtures/anonymous.json';
import { parseSnapshot } from './snapshot';
import { parsedFixture } from './test-fixtures';

describe('parseSnapshot', () => {
  it('parses named and anonymous fixtures', () => {
    const n = parsedFixture(named);
    const a = parsedFixture(anonymous);
    expect(n.survey.anonymous).toBe(false);
    expect(a.survey.anonymous).toBe(true);
    expect(n.questions.map((q) => q.type)).toEqual(['SINGLE', 'MULTIPLE', 'TEXT', 'YES_NO', 'SINGLE']);
  });

  it('rejects format 2 as unsupported-format', () => {
    expect(parseSnapshot({ ...named, format: 2 })).toEqual({
      ok: false,
      error: 'unsupported-format',
      format: 2,
    });
  });

  it('rejects missing questions as malformed', () => {
    const { questions: _questions, ...rest } = named;
    expect(parseSnapshot(rest)).toEqual({ ok: false, error: 'malformed' });
  });

  it('rejects non-objects as malformed', () => {
    expect(parseSnapshot('nope')).toEqual({ ok: false, error: 'malformed' });
    expect(parseSnapshot(null)).toEqual({ ok: false, error: 'malformed' });
  });

  it('rejects an unknown question type as malformed', () => {
    const bad = { ...named, questions: [{ key: 'x', type: 'RANK', text: 't', shownTo: 1 }] };
    expect(parseSnapshot(bad)).toEqual({ ok: false, error: 'malformed' });
  });
});

// Builds a copy of the named fixture with one question replaced.
function withQuestion(index: number, patch: Record<string, unknown>): unknown {
  const questions: unknown[] = [...named.questions];
  questions[index] = { ...named.questions[index], ...patch };
  return { ...named, questions };
}

const MALFORMED = { ok: false, error: 'malformed' };

describe('parseSnapshot rejects bad selectionsPerRespondent keys', () => {
  it.each(['abc', '-1', '1.5', '', ' 1', '1e3'])('treats key %j as malformed', (key) => {
    expect(parseSnapshot(withQuestion(1, { selectionsPerRespondent: { [key]: 3 } }))).toEqual(
      MALFORMED,
    );
  });

  it('accepts digit-only keys', () => {
    const result = parseSnapshot(withQuestion(1, { selectionsPerRespondent: { '0': 1, '10': 2 } }));
    expect(result.ok).toBe(true);
  });
});

describe('parseSnapshot rejects impossible numbers', () => {
  it.each([
    ['negative votes', 0, { options: [{ key: 'a', label: 'A', votes: -1 }] }],
    ['fractional votes', 0, { options: [{ key: 'a', label: 'A', votes: 1.5 }] }],
    ['unsafe votes', 0, { options: [{ key: 'a', label: 'A', votes: 1e308 }] }],
    ['negative shownTo', 0, { shownTo: -1 }],
    ['fractional shownTo', 0, { shownTo: 2.5 }],
    ['negative skipped', 0, { skipped: -1 }],
    ['fractional skipped', 0, { skipped: 0.5 }],
    ['skipped above shownTo', 0, { shownTo: 3, skipped: 4 }],
    ['negative selection count', 1, { selectionsPerRespondent: { '1': -2 } }],
    ['fractional selection count', 1, { selectionsPerRespondent: { '1': 0.5 } }],
  ])('treats %s as malformed', (_name, index, patch) => {
    expect(parseSnapshot(withQuestion(index, patch))).toEqual(MALFORMED);
  });

  it.each([-1, 2.5])('treats participants %j as malformed', (participants) => {
    expect(parseSnapshot({ ...named, totals: { ...named.totals, participants } })).toEqual(
      MALFORMED,
    );
  });

  it('treats negative averageSeconds as malformed', () => {
    expect(parseSnapshot({ ...named, totals: { ...named.totals, averageSeconds: -1 } })).toEqual(
      MALFORMED,
    );
  });

  it('accepts a fractional averageSeconds', () => {
    expect(parsedFixture({ ...named, totals: { ...named.totals, averageSeconds: 59.4 } }).totals.averageSeconds).toBe(59.4);
  });
});

describe('parseSnapshot format handling', () => {
  it.each([0, -1, 1.5])('treats format %j as malformed, not newer', (format) => {
    expect(parseSnapshot({ ...named, format })).toEqual(MALFORMED);
  });

  it('treats the string format "1" as malformed', () => {
    expect(parseSnapshot({ ...named, format: '1' })).toEqual(MALFORMED);
  });
});

describe('parseSnapshot structure', () => {
  it('defaults a missing skipped to 0', () => {
    const { skipped: _skipped, ...question } = named.questions[0];
    expect(parsedFixture({ ...named, questions: [question] }).questions[0].skipped).toBe(0);
  });

  it('treats a non-number skipped as malformed', () => {
    expect(parseSnapshot(withQuestion(0, { skipped: 'x' }))).toEqual(MALFORMED);
  });

  it.each([
    ['votes', { key: 'a', label: 'A' }],
    ['label', { key: 'a', votes: 1 }],
    ['key', { label: 'A', votes: 1 }],
  ])('treats an option missing %s as malformed', (_field, option) => {
    expect(parseSnapshot(withQuestion(0, { options: [option] }))).toEqual(MALFORMED);
  });

  it('treats MULTIPLE without selectionsPerRespondent as malformed', () => {
    const { selectionsPerRespondent: _s, ...question } = named.questions[1];
    expect(parseSnapshot({ ...named, questions: [question] })).toEqual(MALFORMED);
  });

  it('treats TEXT answers that are not an array as malformed', () => {
    expect(parseSnapshot(withQuestion(2, { answers: { text: 'x' } }))).toEqual(MALFORMED);
  });

  it.each([42, true, {}, ['Alex']])('treats a TEXT player of %j as malformed', (player) => {
    expect(parseSnapshot(withQuestion(2, { answers: [{ text: 'x', player }] }))).toEqual(
      MALFORMED,
    );
  });

  it('treats a TEXT answer without text as malformed', () => {
    expect(parseSnapshot(withQuestion(2, { answers: [{ player: 'Alex' }] }))).toEqual(MALFORMED);
  });

  it('reads a missing player as null', () => {
    const question = parsedFixture(withQuestion(2, { answers: [{ text: 'x' }] })).questions[2];
    expect(question.type === 'TEXT' && question.answers).toEqual([{ text: 'x', player: null }]);
  });

  it('drops player names from an anonymous survey, so no part of the page can show them', () => {
    const raw = withQuestion(2, { answers: [{ text: 'x', player: 'Alex' }] }) as typeof named;
    const question = parsedFixture({ ...raw, survey: { ...raw.survey, anonymous: true } }).questions[2];
    expect(question.type === 'TEXT' && question.answers).toEqual([{ text: 'x', player: null }]);
  });

  it('keeps player names in a named survey', () => {
    const question = parsedFixture(withQuestion(2, { answers: [{ text: 'x', player: 'Alex' }] })).questions[2];
    expect(question.type === 'TEXT' && question.answers).toEqual([{ text: 'x', player: 'Alex' }]);
  });

  it('treats an array root as malformed', () => {
    expect(parseSnapshot([named])).toEqual(MALFORMED);
  });

  it('treats a missing survey.id as malformed', () => {
    const { id: _id, ...survey } = named.survey;
    expect(parseSnapshot({ ...named, survey })).toEqual(MALFORMED);
  });

  it('treats a missing totals.participants as malformed', () => {
    expect(parseSnapshot({ ...named, totals: { averageSeconds: 3 } })).toEqual(MALFORMED);
  });

  it('treats non-array questions as malformed', () => {
    expect(parseSnapshot({ ...named, questions: {} })).toEqual(MALFORMED);
  });

  it('defaults the optional fields', () => {
    const result = parseSnapshot({
      format: 1,
      survey: { id: 's', name: 'S' },
      totals: { participants: 0 },
      questions: [],
    });
    expect(result).toEqual({
      ok: true,
      snapshot: {
        format: 1,
        generatedAt: '',
        survey: {
          id: 's',
          name: 'S',
          description: '',
          anonymous: false,
          openedAt: null,
          closedAt: null,
        },
        totals: { participants: 0, averageSeconds: 0 },
        questions: [],
      },
    });
  });

  it('treats only a literal true as anonymous', () => {
    expect(parsedFixture({ ...named, survey: { ...named.survey, anonymous: 'true' } }).survey.anonymous).toBe(false);
  });

  it('drops unknown fields from the parsed snapshot', () => {
    const snapshot = parsedFixture({ ...named, extra: 1, survey: { ...named.survey, extra: 2 } });
    expect(snapshot).not.toHaveProperty('extra');
    expect(snapshot.survey).not.toHaveProperty('extra');
  });
});

describe('parseSnapshot and prototype pollution', () => {
  afterEach(() => {
    delete (Object.prototype as Record<string, unknown>).polluted;
  });

  it('ignores a __proto__ key at the root', () => {
    // JSON.parse creates an own "__proto__" key, as a fetched paste would.
    const raw = JSON.parse(`{"__proto__":{"polluted":1},${JSON.stringify(named).slice(1)}`);
    expect(parseSnapshot(raw).ok).toBe(true);
    expect(({} as Record<string, unknown>).polluted).toBeUndefined();
  });

  it('treats a __proto__ selections key as malformed without polluting', () => {
    const raw = JSON.parse(JSON.stringify(named));
    raw.questions[1].selectionsPerRespondent = JSON.parse('{"__proto__":{"polluted":1},"1":2}');
    expect(parseSnapshot(raw)).toEqual(MALFORMED);
    expect(({} as Record<string, unknown>).polluted).toBeUndefined();
  });

  it('keeps an inherited-looking key like "constructor" out of the selections', () => {
    const raw = JSON.parse(JSON.stringify(named));
    raw.questions[1].selectionsPerRespondent = { constructor: 2 };
    expect(parseSnapshot(raw)).toEqual(MALFORMED);
  });
});
