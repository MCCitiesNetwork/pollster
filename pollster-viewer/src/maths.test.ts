import { barWidth, largest } from './maths';

describe('largest', () => {
  // Rendering 200k rows in jsdom takes ~20s, so the size limit is pinned on the
  // helper; the old Math.max(...rows) threw RangeError at about 125k rows.
  it('finds the largest of 500k values without a RangeError', () => {
    const values = Array.from({ length: 500_000 }, (_, i) => i % 1000);
    expect(largest(values)).toBe(999);
  });

  it('treats an empty list as a largest of 0', () => {
    expect(largest([])).toBe(0);
  });
});

describe('barWidth', () => {
  it('is the share of the largest bar as a CSS width', () => {
    expect(barWidth(1, 4)).toBe('25%');
    expect(barWidth(4, 4)).toBe('100%');
  });

  it('is 0% when every bar is empty, never NaN', () => {
    expect(barWidth(0, 0)).toBe('0%');
  });
});
