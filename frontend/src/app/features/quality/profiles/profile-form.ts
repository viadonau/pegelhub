import { FormBuilder, Validators } from '@angular/forms';

import { QualityProfileConfigDto } from '../../../core/api/quality.dto';

const MAX_LOOKBACK_SECONDS = 7 * 24 * 60 * 60;
const MAX_INTERVAL_SECONDS = 24 * 60 * 60;

/** The editor's form: general settings plus a switch and the thresholds of each rule. */
export function createProfileForm(fb: FormBuilder) {
  return fb.group({
    name: fb.nonNullable.control('', [Validators.required, Validators.maxLength(200)]),
    enabled: fb.nonNullable.control(false),
    inputs: fb.nonNullable.control<string[]>([], Validators.required),
    output: fb.control<string | null>(null),
    lookbackSeconds: fb.nonNullable.control(1200, [
      Validators.required,
      Validators.min(1),
      Validators.max(MAX_LOOKBACK_SECONDS),
    ]),
    intervalSeconds: fb.nonNullable.control(60, [
      Validators.required,
      Validators.min(1),
      Validators.max(MAX_INTERVAL_SECONDS),
    ]),
    rangeEnabled: fb.nonNullable.control(false),
    min: fb.control<number | null>(null),
    max: fb.control<number | null>(null),
    jumpEnabled: fb.nonNullable.control(false),
    jump: fb.control<number | null>(null),
    frozenEnabled: fb.nonNullable.control(false),
    frozen: fb.control<number | null>(null),
    deviationEnabled: fb.nonNullable.control(false),
    deviation: fb.control<number | null>(null),
  });
}

export type ProfileForm = ReturnType<typeof createProfileForm>;
type ProfileFormValue = ReturnType<ProfileForm['getRawValue']>;

export function profileFormValue(config: QualityProfileConfigDto): ProfileFormValue {
  const { rules, ...definition } = config.definition;
  return {
    name: config.name,
    enabled: config.enabled,
    ...definition,
    rangeEnabled: rules.range !== null,
    min: rules.range?.min ?? null,
    max: rules.range?.max ?? null,
    jumpEnabled: rules.jumpThreshold !== null,
    jump: rules.jumpThreshold,
    frozenEnabled: rules.frozenSeconds !== null,
    frozen: rules.frozenSeconds,
    deviationEnabled: rules.maxDeviation !== null,
    deviation: rules.maxDeviation,
  };
}

/** The configuration in the form, or null if it is invalid. A rule that is switched off is null. */
export function profileConfig(form: ProfileForm): QualityProfileConfigDto | null {
  const values = form.getRawValue();
  if (form.invalid || !rulesAreValid(values)) {
    return null;
  }

  return {
    name: values.name.trim(),
    enabled: values.enabled,
    definition: {
      inputs: values.inputs,
      output: values.output,
      lookbackSeconds: values.lookbackSeconds,
      intervalSeconds: values.intervalSeconds,
      rules: {
        range: values.rangeEnabled ? { min: values.min!, max: values.max! } : null,
        jumpThreshold: values.jumpEnabled ? values.jump : null,
        frozenSeconds: values.frozenEnabled ? values.frozen : null,
        maxDeviation: values.deviationEnabled ? values.deviation : null,
      },
    },
  };
}

/** Mirrors Core: zero is a valid threshold, and a frozen duration must be shorter than the window. */
function rulesAreValid(values: ProfileFormValue): boolean {
  const rangeValid = isNumber(values.min) && isNumber(values.max) && values.min <= values.max;
  const jumpValid = isNumber(values.jump) && values.jump >= 0;
  const frozenValid =
    isNumber(values.frozen) && values.frozen >= 1 && values.frozen < values.lookbackSeconds;
  const deviationValid = isNumber(values.deviation) && values.deviation >= 0;

  return (
    (rangeValid || !values.rangeEnabled) &&
    (jumpValid || !values.jumpEnabled) &&
    (frozenValid || !values.frozenEnabled) &&
    (deviationValid || !values.deviationEnabled)
  );
}

function isNumber(value: number | null): value is number {
  return value !== null && Number.isFinite(value);
}
