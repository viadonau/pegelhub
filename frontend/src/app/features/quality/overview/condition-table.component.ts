import { Component, input } from '@angular/core';

import { QualityProfileConditionDto } from '../../../core/api/quality.dto';
import { PhStatusComponent } from '../../../ui/status/status.component';
import { PhTableFrameComponent } from '../../../ui/table-frame/table-frame.component';
import { formatAge, formatTimestamp, qualityLabel, qualityTone } from '../quality-format';

@Component({
  selector: 'ph-condition-table',
  imports: [PhStatusComponent, PhTableFrameComponent],
  templateUrl: './condition-table.component.html',
})
export class PhConditionTableComponent {
  readonly conditions = input.required<readonly QualityProfileConditionDto[]>();

  protected readonly label = qualityLabel;
  protected readonly tone = qualityTone;
  protected readonly age = formatAge;
  protected readonly timestamp = formatTimestamp;
}
