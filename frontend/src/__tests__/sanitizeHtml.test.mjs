// @vitest-environment jsdom
import { describe, it, expect } from 'vitest';
import { sanitizeHtml } from '../utils/sanitizeHtml.js';

describe('sanitizeHtml (NS-05)', () => {
  it('removes scripts and event handlers', () => {
    const out = sanitizeHtml('<p onclick="steal()">Hi<script>alert(1)</script><img src=x onerror="alert(1)"></p>');
    expect(out).toBe('<p>Hi</p>');
  });

  it('drops javascript: and data: links but keeps the text', () => {
    expect(sanitizeHtml('<a href="javascript:alert(1)">x</a>')).not.toMatch(/javascript:/i);
    expect(sanitizeHtml('<a href="data:text/html,<script>alert(1)</script>">x</a>')).not.toMatch(/data:/i);
  });

  it('removes iframes, styles and forms', () => {
    const out = sanitizeHtml('<iframe src="https://evil.test"></iframe><style>*{}</style><form><input></form>ok');
    expect(out).toBe('ok');
  });

  it('keeps basic formatting and hardens links', () => {
    const out = sanitizeHtml('<p><strong>Sea view</strong> <a href="https://example.com">more</a></p>');
    expect(out).toContain('<strong>Sea view</strong>');
    expect(out).toContain('href="https://example.com"');
    expect(out).toContain('rel="noopener noreferrer nofollow"');
    expect(out).toContain('target="_blank"');
  });

  it('handles null and non-strings', () => {
    expect(sanitizeHtml(null)).toBe('');
    expect(sanitizeHtml(undefined)).toBe('');
    expect(sanitizeHtml(42)).toBe('42');
  });
});
