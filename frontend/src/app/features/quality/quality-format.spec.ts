import { HttpErrorResponse } from '@angular/common/http';
import { describe, expect, it } from 'vitest';

import { QualityConditionState, QualityProfileConditionDto } from '../../core/api/quality.dto';
import { byUrgency, formatRules, formatSeconds, requestErrorMessage } from './quality-format';

describe('quality formatting', () => {
  it.each([
    [45, '45 s'],
    [90, '90 s'],
    [1200, '20 Min.'],
    [5400, '90 Min.'],
    [7200, '2 Std.'],
    [86_400, '1 Tag'],
    [604_800, '7 Tage'],
  ])('shows %i seconds in their largest whole unit', (seconds, expected) => {
    expect(formatSeconds(seconds)).toBe(expected);
  });

  it('lists only active rules, including those with a threshold of zero', () => {
    expect(
      formatRules({
        range: { min: -1.5, max: 500 },
        jumpThreshold: 0,
        frozenSeconds: 600,
        maxDeviation: null,
      }),
    ).toEqual(['Wertebereich: -1,5 bis 500', 'Sprung: mehr als 0', 'Stillstand: ab 10 Min.']);
  });

  it('sorts conditions by urgency and then by name', () => {
    const conditions = [
      condition('B', 'OK'),
      condition('A', 'OK'),
      condition('C', 'WARN'),
      condition('D', 'CRIT'),
      condition('E', 'UNKNOWN'),
    ];

    expect(conditions.sort(byUrgency).map((item) => item.name)).toEqual(['D', 'E', 'C', 'A', 'B']);
  });

  it('explains rejected configurations', () => {
    expect(requestErrorMessage(new HttpErrorResponse({ status: 409 }))).toContain('Konflikt');
    expect(requestErrorMessage(new HttpErrorResponse({ status: 400 }))).toContain('ungültig');
    expect(requestErrorMessage(new Error())).toContain('fehlgeschlagen');
  });
});

function condition(name: string, state: QualityConditionState): QualityProfileConditionDto {
  return {
    profileId: name,
    name,
    condition: { state, summary: '', since: null, evaluatedAt: null },
  };
}
