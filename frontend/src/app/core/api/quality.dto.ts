export type QualityConditionState = 'OK' | 'WARN' | 'UNKNOWN' | 'CRIT';
export type QualityRunState = 'PASSED' | 'FINDINGS' | 'INCOMPLETE' | 'ERROR';
export type QualityOutputState = 'NONE' | 'WRITTEN' | 'FAILED';
export type QualityRule = 'RANGE' | 'JUMP' | 'DEVIATION' | 'FROZEN' | 'DATA';

export interface QualityStatusDto {
  enabled: boolean;
}

export interface QualityRulesDto {
  range: { min: number; max: number } | null;
  jumpThreshold: number | null;
  frozenSeconds: number | null;
  maxDeviation: number | null;
}

/** What a profile evaluates and how often; each run keeps a copy. */
export interface QualityDefinitionDto {
  inputs: string[];
  rules: QualityRulesDto;
  lookbackSeconds: number;
  intervalSeconds: number;
  output: string | null;
}

export interface QualityProfileConfigDto {
  name: string;
  enabled: boolean;
  definition: QualityDefinitionDto;
}

export interface QualityProfileDto {
  id: string;
  configuration: QualityProfileConfigDto;
  /** Null while the profile is disabled. */
  nextRunAt: string | null;
  condition: QualityConditionDto | null;
}

/** A profile's current state: one per problem, not one per run. */
export interface QualityConditionDto {
  state: QualityConditionState;
  summary: string;
  since: string | null;
  evaluatedAt: string | null;
}

export interface QualityProfileConditionDto {
  profileId: string;
  name: string;
  condition: QualityConditionDto;
}

/** A finished run; it never changes. */
export interface QualityRunDto {
  id: string;
  profileId: string;
  profileName: string;
  definition: QualityDefinitionDto;
  state: QualityRunState;
  startedAt: string;
  completedAt: string;
  /** Can exceed the number of stored findings. */
  findingCount: number;
  outputState: QualityOutputState;
  error: string | null;
}

export interface QualityFindingDto {
  rule: QualityRule;
  timeSeriesIds: string[];
  observedAt: string | null;
  message: string;
  evidence: Record<string, number>;
}

/** A time series from the metadata catalog. */
export interface TimeSeriesDto {
  id: string;
  observedProperty: string;
  unit: string;
  status: 'active' | 'inactive';
  sourceAssignment: { connectorId: string } | null;
}
