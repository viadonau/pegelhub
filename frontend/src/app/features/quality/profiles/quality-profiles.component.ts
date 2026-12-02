import { Component, computed, inject, Resource, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { ButtonModule } from 'primeng/button';
import { TooltipModule } from 'primeng/tooltip';

import { MonitoringApiService } from '../../../core/api/monitoring-api.service';
import { QualityApiService } from '../../../core/api/quality-api.service';
import { QualityProfileConfigDto, QualityProfileDto } from '../../../core/api/quality.dto';
import { PhEmptyStateComponent } from '../../../ui/empty-state/empty-state.component';
import { PhMessageComponent } from '../../../ui/message/message.component';
import { PhPageSectionComponent } from '../../../ui/page/page-section.component';
import { PhSidePanelComponent } from '../../../ui/side-panel/side-panel.component';
import { requestErrorMessage } from '../quality-format';
import { downloadYaml } from './download-yaml';
import { PhProfileEditorComponent } from './profile-editor.component';
import { PhProfileTableComponent } from './profile-table.component';

/** Profile administration: the list, the editor, and YAML import and export. */
@Component({
  selector: 'app-quality-profiles',
  imports: [
    ButtonModule,
    PhEmptyStateComponent,
    PhMessageComponent,
    PhPageSectionComponent,
    PhProfileEditorComponent,
    PhProfileTableComponent,
    PhSidePanelComponent,
    TooltipModule,
  ],
  templateUrl: './quality-profiles.component.html',
  styleUrl: './quality-profiles.component.scss',
})
export class QualityProfilesComponent {
  private readonly qualityApi = inject(QualityApiService);

  private readonly profilesResource = this.qualityApi.profilesResource();
  private readonly statusResource = this.qualityApi.statusResource();
  private readonly timeSeriesResource = this.qualityApi.timeSeriesResource();
  // Only makes series readable, so it may fail without blocking edits.
  private readonly monitoringResource = inject(MonitoringApiService).timeSeriesCollectionResource();
  private readonly required: readonly Resource<unknown>[] = [
    this.profilesResource,
    this.statusResource,
    this.timeSeriesResource,
  ];

  protected readonly loading = computed(() =>
    this.required.some((resource) => resource.isLoading() && !resource.hasValue()),
  );
  protected readonly loadError = computed(() =>
    this.required.some((resource) => resource.status() === 'error')
      ? 'QA-Konfiguration konnte nicht geladen werden.'
      : null,
  );
  protected readonly ready = computed(() => this.required.every((resource) => resource.hasValue()));

  protected readonly profiles = computed(() =>
    this.profilesResource.hasValue() ? this.profilesResource.value() : [],
  );
  protected readonly timeSeries = computed(() =>
    this.timeSeriesResource.hasValue() ? this.timeSeriesResource.value() : [],
  );
  protected readonly metadata = computed(() =>
    this.monitoringResource.hasValue() ? this.monitoringResource.value().items : [],
  );
  protected readonly executionEnabled = computed(
    () => this.statusResource.hasValue() && this.statusResource.value().enabled,
  );

  protected readonly editorOpen = signal(false);
  protected readonly editing = signal<QualityProfileDto | null>(null);
  protected readonly busy = signal(false);
  protected readonly message = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);

  protected reload(): void {
    this.reloadProfiles();
    this.statusResource.reload();
    this.monitoringResource.reload();
  }

  /** Saving a profile can assign or release an output, which changes its series too. */
  private reloadProfiles(): void {
    this.profilesResource.reload();
    this.timeSeriesResource.reload();
  }

  protected openEditor(profile: QualityProfileDto | null): void {
    this.editing.set(profile);
    this.message.set(null);
    this.error.set(null);
    this.editorOpen.set(true);
  }

  protected closeEditor(): void {
    this.editorOpen.set(false);
    this.error.set(null);
  }

  protected save(config: QualityProfileConfigDto): Promise<void> {
    return this.perform(async () => {
      await firstValueFrom(this.qualityApi.saveProfile(this.editing()?.id ?? null, config));
      this.editorOpen.set(false);
      this.reloadProfiles();
      this.message.set('Profil gespeichert.');
    });
  }

  protected requestRun(id: string): Promise<void> {
    return this.perform(async () => {
      await firstValueFrom(this.qualityApi.requestRun(id));
      this.profilesResource.reload();
      this.message.set('Lauf angefordert.');
    });
  }

  protected exportProfile(id: string): Promise<void> {
    return this.perform(async () => {
      downloadYaml(await firstValueFrom(this.qualityApi.exportProfile(id)), `qa-${id}`);
    });
  }

  protected async importProfile(input: HTMLInputElement): Promise<void> {
    const file = input.files?.item(0);
    if (!file) return;

    await this.perform(async () => {
      await firstValueFrom(this.qualityApi.importProfile(await file.text()));
      this.reloadProfiles();
      this.message.set('Profil importiert.');
    });
    // Choosing the same file again must trigger another change event.
    input.value = '';
  }

  /** Blocks the page's actions while one is in progress, and shows why it failed. */
  private async perform(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    this.message.set(null);
    this.error.set(null);

    try {
      await action();
    } catch (error) {
      this.error.set(requestErrorMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
