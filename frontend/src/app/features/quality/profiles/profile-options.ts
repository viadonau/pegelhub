import { MonitoringTimeSeriesSummaryDto } from '../../../core/api/monitoring.dto';
import { TimeSeriesDto } from '../../../core/api/quality.dto';
import { observedPropertyUnit } from '../../../core/time-series/parameter-legend';

export interface TimeSeriesOption extends TimeSeriesDto {
  label: string;
}

/** Active series, labelled by station and measuring point where monitoring metadata is available. */
export function timeSeriesOptions(
  series: readonly TimeSeriesDto[],
  metadata: readonly MonitoringTimeSeriesSummaryDto[],
): TimeSeriesOption[] {
  return series
    .filter((item) => item.status === 'active')
    .map((item) => {
      const detail = metadata.find((entry) => entry.id === item.id);
      const label = detail
        ? `${detail.station.name} · ${detail.measuringPoint.name} · ${item.observedProperty} (${item.unit})`
        : `${item.observedProperty} · ${item.id}`;
      return { ...item, label };
    });
}

/**
 * The series a profile can write to: they measure the same property as its inputs, are not an input
 * themselves, and have no source other than the profile. Its internal connector has the profile's ID.
 */
export function outputOptions(
  options: readonly TimeSeriesOption[],
  inputs: readonly string[],
  profileId: string | null,
): TimeSeriesOption[] {
  const property = options.find((option) => inputs.includes(option.id))?.observedProperty;
  return options.filter(
    (option) =>
      option.observedProperty === property &&
      !inputs.includes(option.id) &&
      (option.sourceAssignment === null || option.sourceAssignment.connectorId === profileId),
  );
}

/** " (cm)" if the inputs share a canonical unit, otherwise nothing. */
export function thresholdUnitSuffix(
  series: readonly TimeSeriesDto[],
  inputs: readonly string[],
): string {
  const selected = series.filter((item) => inputs.includes(item.id));
  const first = selected.at(0);
  if (!first || selected.some((item) => item.observedProperty !== first.observedProperty)) {
    return '';
  }
  return ` (${observedPropertyUnit(first.observedProperty, first.unit)})`;
}
