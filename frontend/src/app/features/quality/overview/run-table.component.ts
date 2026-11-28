import { Component, input, output } from '@angular/core';
import { ButtonModule } from 'primeng/button';

import { QualityRunDto } from '../../../core/api/quality.dto';
import { PhStatusComponent } from '../../../ui/status/status.component';
import { PhTableFrameComponent } from '../../../ui/table-frame/table-frame.component';
import { formatTimestamp, qualityLabel, qualityTone } from '../quality-format';

/** The run history; a row opens its run. */
@Component({
  selector: 'ph-run-table',
  imports: [ButtonModule, PhStatusComponent, PhTableFrameComponent],
  templateUrl: './run-table.component.html',
})
export class PhRunTableComponent {
  readonly runs = input.required<readonly QualityRunDto[]>();
  readonly open = output<QualityRunDto>();

  protected readonly label = qualityLabel;
  protected readonly tone = qualityTone;
  protected readonly timestamp = formatTimestamp;
}
