import { CONTENT_SECURITY_POLICY } from '../csp';

describe('Content-Security-Policy', () => {
  const directives = new Map(
    CONTENT_SECURITY_POLICY.split(';').map((d) => {
      const [name, ...values] = d.trim().split(/\s+/);
      return [name, values] as const;
    }),
  );

  it("runs only the page's own scripts, never inline or injected ones", () => {
    expect(directives.get('script-src')).toEqual(["'self'"]);
  });

  it('allows no plugins, base URL changes or form posts', () => {
    expect(directives.get('object-src')).toEqual(["'none'"]);
    expect(directives.get('base-uri')).toEqual(["'none'"]);
    expect(directives.get('form-action')).toEqual(["'none'"]);
  });

  it('still lets ?paste= reach any web paste service', () => {
    expect(directives.get('connect-src')).toEqual(['https:', 'http:']);
  });
});
