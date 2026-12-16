import { Component, useEffect, useState, type ReactNode } from 'react';
import { describeError, loadFromLocation, type LoadResult } from './fetchSnapshot';
import { ChoiceResult } from './components/ChoiceResult';
import { ErrorScreen } from './components/ErrorScreen';
import { Header } from './components/Header';
import { TextAnswers } from './components/TextAnswers';
import type { Snapshot } from './snapshot';

interface Props {
  // Injected so tests can supply results without a network. The signal aborts when a newer
  // load replaces this one or the page unmounts.
  load?: (signal: AbortSignal) => Promise<LoadResult>;
}

const FALLBACK_FILE_NAME = 'pollster-report';
const MAX_FILE_NAME = 64;

// The survey id comes from an untrusted paste, so it is reduced to safe characters.
export function downloadFileName(id: string): string {
  const safe = id
    .replace(/[^A-Za-z0-9._-]/g, '_')
    .replace(/^\.+/, '')
    .slice(0, MAX_FILE_NAME);
  return `${safe || FALLBACK_FILE_NAME}.json`;
}

function downloadJson(raw: unknown, id: string) {
  const blob = new Blob([JSON.stringify(raw, null, 2)], { type: 'application/json' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = downloadFileName(id);
  a.click();
  // Some browsers start the download after click() returns, so the URL must outlive it.
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

// Last line of defence: a report that passed validation but still breaks a
// component shows the unreadable-report screen instead of a blank page.
class ReportBoundary extends Component<{ children: ReactNode }, { failed: boolean }> {
  state = { failed: false };

  static getDerivedStateFromError() {
    return { failed: true };
  }

  render() {
    return this.state.failed ? <ErrorScreen failure={{ state: 'malformed' }} /> : this.props.children;
  }
}

function Report({ snapshot, raw, source }: { snapshot: Snapshot; raw: unknown; source: string | null }) {
  const participants = snapshot.totals.participants;
  return (
    <div className="page">
      <Header snapshot={snapshot} source={source} onDownload={() => downloadJson(raw, snapshot.survey.id)} />
      <main>
        {snapshot.questions.map((q) =>
          q.type === 'TEXT' ? (
            <TextAnswers key={q.key} question={q} participants={participants} />
          ) : (
            <ChoiceResult key={q.key} question={q} participants={participants} />
          ),
        )}
      </main>
      <footer className="footer">Generated {snapshot.generatedAt}</footer>
    </div>
  );
}

export function App({ load = (signal) => loadFromLocation(window.location, undefined, signal) }: Props) {
  // Each result carries the number of the load that produced it, so a new load
  // gets a fresh error boundary.
  const [loaded, setLoaded] = useState<{ load: number; result: LoadResult } | null>(null);

  useEffect(() => {
    // Only the newest load may show its result; unmounting retires every load. A replaced load is
    // also aborted, so a large paste is not downloaded and parsed for nothing.
    let latest = 0;
    let running: AbortController | undefined;

    function start() {
      const thisLoad = ++latest;
      running?.abort();
      running = new AbortController();
      setLoaded(null);
      load(running.signal)
        .catch((e: unknown): LoadResult => ({ state: 'network', message: describeError(e) }))
        .then((result) => {
          if (thisLoad === latest) setLoaded({ load: thisLoad, result });
        });
    }

    start();
    // Changing only the #key does not reload the page, so load the new report here.
    window.addEventListener('hashchange', start);
    return () => {
      latest++;
      running?.abort();
      window.removeEventListener('hashchange', start);
    };
    // load is intentionally read once per mount.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  if (!loaded) {
    return (
      <main className="page">
        <p className="meta" role="status">
          Loading report...
        </p>
      </main>
    );
  }
  const { result } = loaded;
  if (result.state !== 'ok') return <ErrorScreen failure={result} />;

  return (
    <ReportBoundary key={loaded.load}>
      <Report snapshot={result.snapshot} raw={result.raw} source={result.source} />
    </ReportBoundary>
  );
}
