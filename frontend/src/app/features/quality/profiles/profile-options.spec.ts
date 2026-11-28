import { describe, expect, it } from 'vitest';

import { TimeSeriesDto } from '../../../core/api/quality.dto';
import { outputOptions, thresholdUnitSuffix, timeSeriesOptions } from './profile-options';

describe('profile options', () => {
  it('offers active series, by name where monitoring knows them', () => {
    const options = timeSeriesOptions(
      [series('known'), series('unknown'), series('retired', { status: 'inactive' })],
      [
        {
          id: 'known',
          observedProperty: 'water-level',
          unit: 'cm',
          measuringPoint: { id: 'point', name: 'Hauptpegel' },
          station: { id: 'station', name: 'Wien', waterBody: 'Donau' },
          latestMeasurement: null,
        },
      ],
    );

    expect(options.map((option) => option.label)).toEqual([
      'Wien · Hauptpegel · water-level (cm)',
      'water-level · unknown',
    ]);
  });

  it('offers outputs of the same property without another source', () => {
    const options = timeSeriesOptions(
      [
        series('input', { sourceAssignment: { connectorId: 'connector' } }),
        series('free'),
        series('own', { sourceAssignment: { connectorId: 'profile' } }),
        series('foreign', { sourceAssignment: { connectorId: 'other' } }),
        series('temperature', { observedProperty: 'water-temperature' }),
      ],
      [],
    );
    const ids = (profileId: string | null) =>
      outputOptions(options, ['input'], profileId).map((option) => option.id);

    expect(ids('profile')).toEqual(['free', 'own']);
    expect(ids(null)).toEqual(['free']);
  });

  it('names the threshold unit only if all inputs share it', () => {
    const catalog = [
      series('level'),
      series('temperature', { observedProperty: 'water-temperature', unit: 'Cel' }),
    ];

    expect(thresholdUnitSuffix(catalog, ['level'])).toBe(' (cm)');
    expect(thresholdUnitSuffix(catalog, ['level', 'temperature'])).toBe('');
    expect(thresholdUnitSuffix(catalog, [])).toBe('');
  });
});

function series(id: string, overrides: Partial<TimeSeriesDto> = {}): TimeSeriesDto {
  return {
    id,
    observedProperty: 'water-level',
    unit: 'cm',
    status: 'active',
    sourceAssignment: null,
    ...overrides,
  };
}
