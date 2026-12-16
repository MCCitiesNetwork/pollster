import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { applyStoredTheme, ThemeToggle } from './ThemeToggle';

function stubMatchMedia(dark: boolean) {
  Object.defineProperty(window, 'matchMedia', {
    configurable: true,
    value: (query: string) => ({ matches: dark && query.includes('dark'), media: query }),
  });
}

describe('ThemeToggle', () => {
  afterEach(() => {
    delete (window as { matchMedia?: unknown }).matchMedia;
    vi.restoreAllMocks();
  });

  it('applyStoredTheme applies a stored choice', () => {
    localStorage.setItem('pollster-theme', 'dark');
    applyStoredTheme();
    expect(document.documentElement.dataset.theme).toBe('dark');
  });

  it('applyStoredTheme leaves the theme alone without a stored choice', () => {
    applyStoredTheme();
    expect(document.documentElement.dataset.theme).toBeUndefined();
  });

  it('applyStoredTheme ignores an invalid stored value', () => {
    localStorage.setItem('pollster-theme', 'red');
    applyStoredTheme();
    expect(document.documentElement.dataset.theme).toBeUndefined();
  });

  it('starts dark from a stored "dark"', () => {
    localStorage.setItem('pollster-theme', 'dark');
    render(<ThemeToggle />);
    expect(screen.getByRole('button', { name: 'Switch to light theme' })).toHaveTextContent('Light');
  });

  it('starts dark when the system prefers dark', () => {
    stubMatchMedia(true);
    render(<ThemeToggle />);
    expect(screen.getByRole('button', { name: 'Switch to light theme' })).toBeInTheDocument();
  });

  it('prefers a stored "light" over a dark system theme', () => {
    stubMatchMedia(true);
    localStorage.setItem('pollster-theme', 'light');
    render(<ThemeToggle />);
    expect(screen.getByRole('button', { name: 'Switch to dark theme' })).toBeInTheDocument();
  });

  it('ignores an invalid stored value', () => {
    stubMatchMedia(false);
    localStorage.setItem('pollster-theme', 'red');
    render(<ThemeToggle />);
    expect(screen.getByRole('button', { name: 'Switch to dark theme' })).toBeInTheDocument();
  });

  it('toggles to dark and back to light', async () => {
    const user = userEvent.setup();
    render(<ThemeToggle />);
    await user.click(screen.getByRole('button', { name: 'Switch to dark theme' }));
    await user.click(screen.getByRole('button', { name: 'Switch to light theme' }));
    expect(document.documentElement.dataset.theme).toBe('light');
    expect(localStorage.getItem('pollster-theme')).toBe('light');
  });

  it('keeps working when localStorage throws', async () => {
    const user = userEvent.setup();
    vi.spyOn(localStorage, 'getItem').mockImplementation(() => {
      throw new Error('denied');
    });
    vi.spyOn(localStorage, 'setItem').mockImplementation(() => {
      throw new Error('denied');
    });
    expect(() => applyStoredTheme()).not.toThrow();
    render(<ThemeToggle />);
    await user.click(screen.getByRole('button', { name: 'Switch to dark theme' }));
    expect(document.documentElement.dataset.theme).toBe('dark');
    expect(screen.getByRole('button', { name: 'Switch to light theme' })).toBeInTheDocument();
  });
});
