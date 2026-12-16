import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import type { SnapshotQuestion } from '../snapshot';
import { TextAnswers } from './TextAnswers';

type TextQuestion = Extract<SnapshotQuestion, { type: 'TEXT' }>;

function question(answers: TextQuestion['answers']): TextQuestion {
  return { key: 'q', type: 'TEXT', text: 'Thoughts?', shownTo: answers.length, skipped: 0, answers };
}

function many(n: number): TextQuestion['answers'] {
  return Array.from({ length: n }, (_, i) => ({ text: `Answer ${i + 1}`, player: null }));
}

describe('TextAnswers search and paging', () => {
  it('goes back a page with Previous', async () => {
    const user = userEvent.setup();
    render(<TextAnswers question={question(many(25))} participants={25} />);
    await user.click(screen.getByRole('button', { name: 'Next' }));
    expect(screen.getByText('Page 2 of 2')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Previous' }));
    expect(screen.getByText('Page 1 of 2')).toBeInTheDocument();
    expect(screen.getAllByRole('listitem')[0]).toHaveTextContent('Answer 1');
    expect(screen.getByRole('button', { name: 'Previous' })).toBeDisabled();
  });

  it('returns to page 1 when the search changes', async () => {
    const user = userEvent.setup();
    render(<TextAnswers question={question(many(45))} participants={45} />);
    await user.click(screen.getByRole('button', { name: 'Next' }));
    await user.click(screen.getByRole('button', { name: 'Next' }));
    expect(screen.getByText('Page 3 of 3')).toBeInTheDocument();
    // "answer" matches every answer, so there are still three pages.
    await user.type(screen.getByRole('searchbox'), 'answer');
    expect(screen.getByText('Page 1 of 3')).toBeInTheDocument();
  });

  it('searches without regard to case', async () => {
    const user = userEvent.setup();
    render(
      <TextAnswers
        question={question([
          { text: 'More TREES', player: null },
          { text: 'Less lag', player: null },
        ])}
        participants={2}
      />,
    );
    await user.type(screen.getByRole('searchbox'), 'trees');
    expect(screen.getByText('1 answer')).toBeInTheDocument();
    expect(screen.getByRole('listitem')).toHaveTextContent('More TREES');
  });

  it('shows every answer for a whitespace-only search', async () => {
    const user = userEvent.setup();
    render(<TextAnswers question={question(many(3))} participants={3} />);
    await user.type(screen.getByRole('searchbox'), '   ');
    expect(screen.getByText('3 answers')).toBeInTheDocument();
  });

  it('matches the player name in a named survey', async () => {
    const user = userEvent.setup();
    render(
      <TextAnswers
        question={question([
          { text: 'More trees', player: 'Alex' },
          { text: 'Fewer taxes', player: 'Sam' },
        ])}
        participants={2}
      />,
    );
    await user.type(screen.getByRole('searchbox'), 'alex');
    expect(screen.getByRole('listitem')).toHaveTextContent('More trees');
  });

  it('shows no player span when a named answer has no player', () => {
    render(
      <TextAnswers
        question={question([{ text: 'Hi', player: null }])}
        participants={1}
      />,
    );
    expect(document.querySelector('.answer-player')).toBeNull();
  });


  it('hides the pager for a single page', () => {
    render(<TextAnswers question={question(many(20))} participants={20} />);
    expect(screen.queryByRole('navigation', { name: 'Pagination' })).not.toBeInTheDocument();
  });
});
