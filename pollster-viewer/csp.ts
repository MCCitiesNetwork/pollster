import type { Plugin } from 'vite';

/**
 * The page's Content-Security-Policy. GitHub Pages cannot send headers, so it goes in a meta tag,
 * added to the built page only: the dev server needs inline styles and a websocket.
 *
 * Text from a report is always rendered as text, so this is a second guard: if an escaping bug ever
 * let markup through, no script, plugin, form or base URL from it would load. connect-src stays
 * open to any http(s) host because ?paste= may name any paste service.
 */
export const CONTENT_SECURITY_POLICY = [
  "default-src 'self'",
  "script-src 'self'",
  "style-src 'self'",
  "img-src 'self' data:",
  'connect-src https: http:',
  "object-src 'none'",
  "base-uri 'none'",
  "form-action 'none'",
].join('; ');

export function contentSecurityPolicy(): Plugin {
  return {
    name: 'pollster-csp',
    apply: 'build',
    transformIndexHtml() {
      return [
        {
          tag: 'meta',
          attrs: { 'http-equiv': 'Content-Security-Policy', content: CONTENT_SECURITY_POLICY },
          injectTo: 'head-prepend',
        },
      ];
    },
  };
}
