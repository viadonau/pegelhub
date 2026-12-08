import { HttpErrorResponse } from '@angular/common/http';

import {
  QualityConditionState,
  QualityOutputState,
  QualityProfileConditionDto,
  QualityRule,
  QualityRulesDto,
  QualityRunDto,
  QualityRunState,
} from '../../core/api/quality.dto';
import { formatRelativeMeasurementAge, UI_LOCALE } from '../../core/measurement/measurement-format';
import { PhStatusTone } from '../../ui/status/status.component';

type QualityValue = QualityConditionState | QualityRunState | QualityOutputState | QualityRule;

const LABELS: Record<QualityValue, string> = {
  OK: 'OK',
  WARN: 'Warnung',
  UNKNOWN: 'Unbekannt',
  CRIT: 'Kritisch',
  PASSED: 'Unauffällig',
  FINDINGS: 'Befunde',
  INCOMPLETE: 'Unvollständig',
  ERROR: 'Fehler',
  NONE: 'Keine',
  WRITTEN: 'Geschrieben',
  FAILED: 'Fehlgeschlagen',
  RANGE: 'Wertebereich',
  JUMP: 'Sprung',
  DEVIATION: 'Abweichung',
  FROZEN: 'Stillstand',
  DATA: 'Eingangsdaten',
};

/** Everything else is neutral. */
const TONES: Partial<Record<QualityValue, PhStatusTone>> = {
  OK: 'success',
  PASSED: 'success',
  WRITTEN: 'success',
  WARN: 'warn',
  FINDINGS: 'warn',
  FROZEN: 'warn',
  CRIT: 'danger',
  ERROR: 'danger',
  FAILED: 'danger',
  RANGE: 'danger',
  JUMP: 'danger',
  DEVIATION: 'danger',
};

const EVIDENCE_LABELS: Record<string, string> = {
  value: 'Wert',
  previous: 'Vorheriger Wert',
  min: 'Minimum',
  max: 'Maximum',
};

/** What needs attention first, as in Checkmk. */
export const CONDITION_ORDER: readonly QualityConditionState[] = ['CRIT', 'UNKNOWN', 'WARN', 'OK'];

const timestampFormatter = new Intl.DateTimeFormat(UI_LOCALE, {
  dateStyle: 'medium',
  timeStyle: 'medium',
});

export function qualityLabel(value: QualityValue): string {
  return LABELS[value];
}

export function qualityTone(value: QualityValue): PhStatusTone {
  return TONES[value] ?? 'neutral';
}

export function byUrgency(a: QualityProfileConditionDto, b: QualityProfileConditionDto): number {
  const order =
    CONDITION_ORDER.indexOf(a.condition.state) - CONDITION_ORDER.indexOf(b.condition.state);
  return order || a.name.localeCompare(b.name, UI_LOCALE);
}

/** Date and time with seconds, because runs can be seconds apart. */
export function formatTimestamp(value: string): string {
  return timestampFormatter.format(new Date(value));
}

/** "vor 5 Min." for recent moments, otherwise the timestamp. */
export function formatAge(value: string): string {
  return formatRelativeMeasurementAge(value) ?? formatTimestamp(value);
}

/** A configured duration in its largest whole unit: "45 s", "20 Min.", "2 Std.", "7 Tage". */
export function formatSeconds(seconds: number): string {
  if (seconds % 60 !== 0) return `${formatNumber(seconds)} s`;

  const minutes = seconds / 60;
  if (minutes % 60 !== 0) return `${formatNumber(minutes)} Min.`;

  const hours = minutes / 60;
  if (hours % 24 !== 0) return `${formatNumber(hours)} Std.`;

  const days = hours / 24;
  return days === 1 ? '1 Tag' : `${formatNumber(days)} Tage`;
}

/** How long a run took: "0,4 s", "12 s". */
export function formatRunDuration(run: QualityRunDto): string {
  const seconds = (Date.parse(run.completedAt) - Date.parse(run.startedAt)) / 1000;
  return `${seconds.toLocaleString(UI_LOCALE, { maximumFractionDigits: 1 })} s`;
}

export function formatEvidence(evidence: Record<string, number>): string {
  return Object.entries(evidence)
    .map(([key, value]) => `${EVIDENCE_LABELS[key] ?? key}: ${formatNumber(value)}`)
    .join(' · ');
}

/** The active rules with their thresholds. */
export function formatRules(rules: QualityRulesDto): string[] {
  const result: string[] = [];
  if (rules.range) {
    const { min, max } = rules.range;
    result.push(`${LABELS.RANGE}: ${formatNumber(min)} bis ${formatNumber(max)}`);
  }
  if (rules.jumpThreshold !== null) {
    result.push(`${LABELS.JUMP}: mehr als ${formatNumber(rules.jumpThreshold)}`);
  }
  if (rules.frozenSeconds !== null) {
    result.push(`${LABELS.FROZEN}: ab ${formatSeconds(rules.frozenSeconds)}`);
  }
  if (rules.maxDeviation !== null) {
    result.push(`${LABELS.DEVIATION}: mehr als ${formatNumber(rules.maxDeviation)}`);
  }
  return result;
}

export function requestErrorMessage(error: unknown): string {
  const status = error instanceof HttpErrorResponse ? error.status : null;
  if (status === 409) {
    return 'Die Konfiguration steht im Konflikt mit einer bestehenden Zuordnung oder einem anderen Profil.';
  }
  if (status === 400) {
    return 'Die Konfiguration ist ungültig. Bitte Regeln und Zeitreihen prüfen.';
  }
  return 'Die Anfrage ist fehlgeschlagen. Bitte erneut versuchen.';
}

function formatNumber(value: number): string {
  return value.toLocaleString(UI_LOCALE, { maximumFractionDigits: 6 });
}
