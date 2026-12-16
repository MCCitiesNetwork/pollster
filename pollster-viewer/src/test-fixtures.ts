import { parseSnapshot, type Snapshot } from './snapshot';

/** Parses a fixture that must be valid; throws if it is not. */
export function parsedFixture(raw: unknown): Snapshot {
  const parsed = parseSnapshot(raw);
  if (!parsed.ok) throw new Error('fixture invalid');
  return parsed.snapshot;
}
