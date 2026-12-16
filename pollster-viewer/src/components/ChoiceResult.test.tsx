import { render, screen, within } from '@testing-library/react';
import type { SnapshotQuestion } from '../snapshot';
import { ChoiceResult, percent } from './ChoiceResult';

type ChoiceQuestion = Extract<SnapshotQuestion, { options: unknown }>;

function single(patch: Partial<ChoiceQuestion> = {}): ChoiceQuestion {
  return {
    key: 'q',
    type: 'SINGLE',
    text: 'Pick one',
    shownTo: 10,
    skipped: 0,
    options: [
      { key: 'a', label: 'A', votes: 6 },
      { key: 'b', label: 'B', votes: 4 },
    ],
    ...patch,
  } as ChoiceQuestion;
}

describe('ChoiceResult', () => {
  it('shows 0% and no NaN when nobody saw the question', () => {
    render(
      <ChoiceResult
        question={single({
          shownTo: 0,
          options: [
            { key: 'a', label: 'A', votes: 0 },
            { key: 'b', label: 'B', votes: 0 },
          ],
        })}
        participants={0}
      />,
    );
    const items = screen.getAllByRole('listitem');
    for (const item of items) expect(item).toHaveTextContent('0%');
    expect(document.body.innerHTML).not.toMatch(/NaN|Infinity/);
  });

  it('keeps the original order for options with tied votes', () => {
    render(
      <ChoiceResult
        question={single({
          options: [
            { key: 'a', label: 'First', votes: 3 },
            { key: 'b', label: 'Second', votes: 5 },
            { key: 'c', label: 'Third', votes: 3 },
          ],
        })}
        participants={10}
      />,
    );
    const labels = screen.getAllByRole('listitem').map((li) => li.querySelector('.bar-label')?.textContent);
    expect(labels).toEqual(['Second', 'First', 'Third']);
  });

  it('hides the meta line when everyone saw it and nobody skipped', () => {
    render(<ChoiceResult question={single()} participants={10} />);
    expect(screen.queryByText(/Shown to/)).not.toBeInTheDocument();
  });

  it('hides the meta line when shownTo exceeds participants and nobody skipped', () => {
    render(<ChoiceResult question={single({ shownTo: 12 })} participants={10} />);
    expect(screen.queryByText(/Shown to/)).not.toBeInTheDocument();
  });

  it('shows the meta line for a conditional question', () => {
    render(<ChoiceResult question={single({ shownTo: 4 })} participants={10} />);
    expect(screen.getByText('Shown to 4 of 10')).toBeInTheDocument();
  });

  it('shows the meta line when someone skipped', () => {
    render(<ChoiceResult question={single({ skipped: 1 })} participants={10} />);
    expect(screen.getByText(/Shown to 10 of 10 · 1 skipped/)).toBeInTheDocument();
  });

  it('renders markup in the question and option labels literally', () => {
    render(
      <ChoiceResult
        question={single({
          text: '<script>alert(1)</script>',
          options: [{ key: 'a', label: '<i>A</i>', votes: 1 }],
        })}
        participants={10}
      />,
    );
    expect(screen.getByRole('heading')).toHaveTextContent('<script>alert(1)</script>');
    expect(within(screen.getByRole('listitem')).getByText('<i>A</i>')).toBeInTheDocument();
    expect(document.querySelector('section script, section i')).toBeNull();
  });
});

describe('percent', () => {
  it('returns 0 for a zero base', () => {
    expect(percent(5, 0)).toBe(0);
  });

  it('rounds to the nearest whole percent', () => {
    expect(percent(1, 3)).toBe(33);
    expect(percent(2, 3)).toBe(67);
  });
});
