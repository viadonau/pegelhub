import { Component, computed, input } from '@angular/core';

import { QualityProfileConditionDto } from '../../../core/api/quality.dto';
import { CONDITION_ORDER, qualityLabel, qualityTone } from '../quality-format';

/** How many profiles are in each state, most urgent first. */
@Component({
  selector: 'ph-condition-summary',
  templateUrl: './condition-summary.component.html',
  styleUrl: './condition-summary.component.scss',
})
export class PhConditionSummaryComponent {
  readonly conditions = input.required<readonly QualityProfileConditionDto[]>();

  protected readonly tiles = computed(() =>
    CONDITION_ORDER.map((state) => ({
      state,
      label: qualityLabel(state),
      tone: qualityTone(state),
      count: this.conditions().filter((profile) => profile.condition.state === state).length,
    })),
  );
}
