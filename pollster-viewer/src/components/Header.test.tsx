import { render, screen } from '@testing-library/react';
import named from '../fixtures/named.json';
import type { Snapshot } from '../snapshot';
import { parsedFixture } from '../test-fixtures';
import { Header } from './Header';
import { formatDuration } from './SummaryTiles';

function snapshot(survey: Partial<Snapshot['survey']>): Snapshot {
  const parsed = parsedFixture(named);
  return { ...parsed, survey: { ...parsed.survey, ...survey } };
}

describe('Header dates', () => {
  it('shows "Ran ... to ..." when opened and closed', () => {
    render(
      <Header snapshot={snapshot({ closedAt: '2026-10-20T09:00:00Z' })} source={null} onDownload={() => {}} />,
    );
    expect(screen.getByText('Ran 2026-10-01 to 2026-10-20')).toBeInTheDocument();
  });

  it('shows "Open since ..." when not closed', () => {
    render(<Header snapshot={snapshot({ closedAt: null })} source={null} onDownload={() => {}} />);
    expect(screen.getByText('Open since 2026-10-01')).toBeInTheDocument();
  });

  it('shows dates in UTC', () => {
    render(
      <Header
        snapshot={snapshot({ openedAt: '2026-10-01T23:30:00-05:00', closedAt: null })}
        source={null}
        onDownload={() => {}}
      />,
    );
    expect(screen.getByText('Open since 2026-10-02')).toBeInTheDocument();
  });

  it('hides the date line when openedAt is not a date', () => {
    render(<Header snapshot={snapshot({ openedAt: 'soon', closedAt: null })} source={null} onDownload={() => {}} />);
    expect(screen.queryByText(/Open since|Ran /)).not.toBeInTheDocument();
  });

  it('shows "Open since" when closedAt is not a date', () => {
    render(<Header snapshot={snapshot({ closedAt: 'never' })} source={null} onDownload={() => {}} />);
    expect(screen.getByText('Open since 2026-10-01')).toBeInTheDocument();
  });

  it('hides the date line when never opened', () => {
    render(<Header snapshot={snapshot({ openedAt: null, closedAt: '2026-10-20T09:00:00Z' })} source={null} onDownload={() => {}} />);
    expect(screen.queryByText(/Open since|Ran /)).not.toBeInTheDocument();
  });

  it('renders markup in the name and description literally', () => {
    render(
      <Header
        snapshot={snapshot({ name: '<img src=x onerror=alert(1)>', description: '<b>bold</b>' })}
        source={null}
        onDownload={() => {}}
      />,
    );
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('<img src=x onerror=alert(1)>');
    expect(screen.getByText('<b>bold</b>')).toBeInTheDocument();
    expect(document.querySelector('header img, header b')).toBeNull();
  });
});

describe('formatDuration', () => {
  it.each([
    [0, '0s'],
    [59.4, '59s'],
    [59.5, '1m'],
    [60, '1m'],
    [184, '3m 4s'],
    [3600, '60m'],
  ])('formats %d seconds as %s', (seconds, text) => {
    expect(formatDuration(seconds)).toBe(text);
  });
});

describe('Header source', () => {
  it('names where the data came from when it is not the usual paste service', () => {
    render(<Header snapshot={snapshot({})} source="paste.example.com" onDownload={() => {}} />);
    expect(screen.getByText(/Data from paste\.example\.com/)).toBeInTheDocument();
  });

  it('says nothing about the source for the usual paste service', () => {
    render(<Header snapshot={snapshot({})} source={null} onDownload={() => {}} />);
    expect(screen.queryByText(/Data from/)).not.toBeInTheDocument();
  });
});
