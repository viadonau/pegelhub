import { FormBuilder } from '@angular/forms';
import { describe, expect, it } from 'vitest';

import { QualityProfileConfigDto } from '../../../core/api/quality.dto';
import { createProfileForm, profileConfig, profileFormValue } from './profile-form';

const CONFIG: QualityProfileConfigDto = {
  name: 'Donau',
  enabled: true,
  definition: {
    inputs: ['a', 'b'],
    rules: { range: { min: 0, max: 500 }, jumpThreshold: 0, frozenSeconds: 600, maxDeviation: 5 },
    lookbackSeconds: 1200,
    intervalSeconds: 60,
    output: 'mean',
  },
};

describe('profile form', () => {
  it('returns the configuration it was filled with', () => {
    expect(profileConfig(filledForm())).toEqual(CONFIG);
  });

  it('drops the thresholds of rules that are switched off', () => {
    const form = filledForm();
    form.patchValue({
      rangeEnabled: false,
      jumpEnabled: false,
      frozenEnabled: false,
      deviationEnabled: false,
    });

    expect(profileConfig(form)?.definition.rules).toEqual({
      range: null,
      jumpThreshold: null,
      frozenSeconds: null,
      maxDeviation: null,
    });
  });

  it.each([
    ['no name', { name: '' }],
    ['no input', { inputs: [] }],
    ['a reversed range', { min: 501 }],
    ['a missing threshold', { jump: null }],
    ['a negative threshold', { deviation: -1 }],
    ['a frozen duration as long as the window', { frozen: 1200 }],
    ['a window of more than seven days', { lookbackSeconds: 604_801 }],
  ])('rejects %s', (_, value) => {
    const form = filledForm();
    form.patchValue(value);

    expect(profileConfig(form)).toBeNull();
  });
});

function filledForm() {
  const form = createProfileForm(new FormBuilder());
  form.setValue(profileFormValue(CONFIG));
  return form;
}
