import { Component, computed, inject, input, signal } from '@angular/core';

import { QUALITY_PAGE_SIZE, QualityApiService } from '../../../core/api/quality-api.service';
import { PhContentStateComponent } from '../../../ui/content-state/content-state.component';
import { PhPagerComponent } from '../../../ui/pager/pager.component';
import { PhStatusComponent } from '../../../ui/status/status.component';
import { formatEvidence, formatTimestamp, qualityLabel, qualityTone } from '../quality-format';
import { PhSeriesLinksComponent } from './series-links.component';

/** The stored findings of a run, page by page. */
@Component({
  selector: 'ph-run-findings',
  imports: [PhContentStateComponent, PhPagerComponent, PhSeriesLinksComponent, PhStatusComponent],
  templateUrl: './run-findings.component.html',
  styleUrl: './run-findings.component.scss',
})
export class PhRunFindingsComponent {
  readonly runId = input.required<string>();
  readonly findingCount = input.required<number>();
  readonly seriesNames = input.required<ReadonlyMap<string, string>>();

  protected readonly offset = signal(0);
  protected readonly pageSize = QUALITY_PAGE_SIZE;
  private readonly findingsResource = inject(QualityApiService).findingsResource(
    this.runId,
    this.offset,
  );
  protected readonly findings = computed(() =>
    this.findingsResource.hasValue() ? this.findingsResource.value().items : [],
  );
  protected readonly storedCount = computed(() =>
    this.findingsResource.hasValue() ? this.findingsResource.value().total : 0,
  );
  protected readonly loading = this.findingsResource.isLoading;
  protected readonly error = computed(() =>
    this.findingsResource.status() === 'error' ? 'Befunde konnten nicht geladen werden.' : null,
  );

  protected readonly label = qualityLabel;
  protected readonly tone = qualityTone;
  protected readonly timestamp = formatTimestamp;
  protected readonly evidence = formatEvidence;
}
