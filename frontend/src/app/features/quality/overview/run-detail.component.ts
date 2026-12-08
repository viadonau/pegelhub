import { Component, computed, inject, input } from '@angular/core';

import { MonitoringApiService } from '../../../core/api/monitoring-api.service';
import { QualityRunDto } from '../../../core/api/quality.dto';
import { PhEmptyStateComponent } from '../../../ui/empty-state/empty-state.component';
import { PhMessageComponent } from '../../../ui/message/message.component';
import { PhStatusComponent } from '../../../ui/status/status.component';
import {
  formatRules,
  formatRunDuration,
  formatSeconds,
  formatTimestamp,
  qualityLabel,
  qualityTone,
} from '../quality-format';
import { PhRunFindingsComponent } from './run-findings.component';
import { PhSeriesLinksComponent } from './series-links.component';

/** A run's result, the definition it evaluated and its findings. */
@Component({
  selector: 'ph-run-detail',
  imports: [
    PhEmptyStateComponent,
    PhMessageComponent,
    PhRunFindingsComponent,
    PhSeriesLinksComponent,
    PhStatusComponent,
  ],
  templateUrl: './run-detail.component.html',
  styleUrl: './run-detail.component.scss',
})
export class PhRunDetailComponent {
  readonly run = input.required<QualityRunDto>();

  private readonly monitoringResource = inject(MonitoringApiService).timeSeriesCollectionResource();
  protected readonly seriesNames = computed(() => {
    const series = this.monitoringResource.hasValue() ? this.monitoringResource.value().items : [];
    return new Map(
      series.map((item) => [item.id, `${item.measuringPoint.name} · ${item.station.name}`]),
    );
  });
  protected readonly rules = computed(() => formatRules(this.run().definition.rules));

  protected readonly label = qualityLabel;
  protected readonly tone = qualityTone;
  protected readonly timestamp = formatTimestamp;
  protected readonly duration = formatRunDuration;
  protected readonly seconds = formatSeconds;
}
