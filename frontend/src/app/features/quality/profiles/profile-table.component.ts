import { Component, input, output } from '@angular/core';
import { ButtonModule } from 'primeng/button';
import { TooltipModule } from 'primeng/tooltip';

import { QualityDefinitionDto, QualityProfileDto } from '../../../core/api/quality.dto';
import { PhStatusComponent } from '../../../ui/status/status.component';
import { PhTableFrameComponent } from '../../../ui/table-frame/table-frame.component';
import { formatSeconds, formatTimestamp } from '../quality-format';

@Component({
  selector: 'ph-profile-table',
  imports: [ButtonModule, PhStatusComponent, PhTableFrameComponent, TooltipModule],
  templateUrl: './profile-table.component.html',
  styleUrl: './profile-table.component.scss',
})
export class PhProfileTableComponent {
  readonly profiles = input.required<readonly QualityProfileDto[]>();
  readonly executionEnabled = input(false);
  readonly busy = input(false);
  readonly edit = output<QualityProfileDto>();
  readonly requestRun = output<string>();
  readonly export = output<string>();

  protected readonly timestamp = formatTimestamp;

  protected summary(definition: QualityDefinitionDto): string {
    const count = definition.inputs.length;
    const parts = [
      count === 1 ? '1 Zeitreihe' : `${count} Zeitreihen`,
      `Fenster ${formatSeconds(definition.lookbackSeconds)}`,
      `alle ${formatSeconds(definition.intervalSeconds)}`,
    ];
    if (definition.output) {
      parts.push('mit Ausgabe');
    }
    return parts.join(' · ');
  }
}
