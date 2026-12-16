// A loop, not Math.max(...values): spreading one argument per value overflows
// the stack once a paste holds a few hundred thousand keys.
/** The largest of the values, or 0 for an empty list. */
export function largest(values: number[]): number {
  let max = 0;
  for (const v of values) {
    if (v > max) max = v;
  }
  return max;
}

/** A bar's CSS width as its share of the largest bar; 0% when every bar is empty. */
export function barWidth(value: number, max: number): string {
  return `${max > 0 ? (value / max) * 100 : 0}%`;
}
