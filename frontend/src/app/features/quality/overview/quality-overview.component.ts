import { Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { ButtonModule } from 'primeng/button';
import { TooltipModule } from 'primeng/tooltip';

import { QUALITY_PAGE_SIZE, QualityApiService } from '../../../core/api/quality-api.service';
import { QualityRunDto } from '../../../core/api/quality.dto';
import { PhEmptyStateComponent } from '../../../ui/empty-state/empty-state.component';
import { PhPageSectionComponent } from '../../../ui/page/page-section.component';
import { PhPagerComponent } from '../../../ui/pager/pager.component';
import { PhSidePanelComponent } from '../../../ui/side-panel/side-panel.component';
import { byUrgency } from '../quality-format';
import { PhConditionSummaryComponent } from './condition-summary.component';
import { PhConditionTableComponent } from './condition-table.component';
import { PhRunDetailComponent } from './run-detail.component';
import { PhRunTableComponent } from './run-table.component';

const REFRESH_MILLISECONDS = 30_000;

/** Current conditions and run history, kept up to date while the page is open. */
@Component({
  selector: 'app-quality-overview',
  imports: [
    ButtonModule,
    PhConditionSummaryComponent,
    PhConditionTableComponent,
    PhEmptyStateComponent,
    PhPageSectionComponent,
    PhPagerComponent,
    PhRunDetailComponent,
    PhRunTableComponent,
    PhSidePanelComponent,
    TooltipModule,
  ],
  templateUrl: './quality-overview.component.html',
  styleUrl: './quality-overview.component.scss',
})
export class QualityOverviewComponent {
  private readonly qualityApi = inject(QualityApiService);

  private readonly conditionsResource = this.qualityApi.conditionsResource();
  protected readonly conditions = computed(() =>
    this.conditionsResource.hasValue() ? [...this.conditionsResource.value()].sort(byUrgency) : [],
  );
  // A refresh keeps the current content instead of showing a spinner.
  protected readonly conditionsLoading = computed(
    () => this.conditionsResource.isLoading() && !this.conditionsResource.hasValue(),
  );
  protected readonly conditionsError = computed(() =>
    this.conditionsResource.status() === 'error' ? 'Zustände konnten nicht geladen werden.' : null,
  );

  protected readonly offset = signal(0);
  protected readonly pageSize = QUALITY_PAGE_SIZE;
  protected readonly runsResource = this.qualityApi.runsResource(this.offset);
  protected readonly runs = computed(() =>
    this.runsResource.hasValue() ? this.runsResource.value().items : [],
  );
  protected readonly totalRuns = computed(() =>
    this.runsResource.hasValue() ? this.runsResource.value().total : 0,
  );
  protected readonly runsLoading = computed(
    () => this.runsResource.isLoading() && !this.runsResource.hasValue(),
  );
  protected readonly runsError = computed(() =>
    this.runsResource.status() === 'error' ? 'Prüfläufe konnten nicht geladen werden.' : null,
  );

  protected readonly openedRun = signal<QualityRunDto | null>(null);

  constructor() {
    const timer = setInterval(() => this.refresh(), REFRESH_MILLISECONDS);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
  }

  protected refresh(): void {
    this.conditionsResource.reload();
    this.runsResource.reload();
  }
}
