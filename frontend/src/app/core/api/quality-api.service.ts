import { HttpClient, httpResource } from '@angular/common/http';
import { inject, Injectable, Signal } from '@angular/core';

import { CoreApiUrlService } from './core-api-url.service';
import { PageDto } from './page.dto';
import {
  QualityFindingDto,
  QualityProfileConditionDto,
  QualityProfileConfigDto,
  QualityProfileDto,
  QualityRunDto,
  QualityStatusDto,
  TimeSeriesDto,
} from './quality.dto';

export const QUALITY_PAGE_SIZE = 25;

@Injectable({ providedIn: 'root' })
export class QualityApiService {
  private readonly http = inject(HttpClient);
  private readonly apiUrl = inject(CoreApiUrlService);

  statusResource() {
    return httpResource<QualityStatusDto>(() => this.apiUrl.url('/quality/status'));
  }

  conditionsResource() {
    return httpResource<QualityProfileConditionDto[]>(() => this.apiUrl.url('/quality/conditions'));
  }

  runsResource(offset: Signal<number>) {
    return httpResource<PageDto<QualityRunDto>>(() => ({
      url: this.apiUrl.url('/quality/runs'),
      params: { offset: offset(), limit: QUALITY_PAGE_SIZE },
    }));
  }

  findingsResource(runId: Signal<string>, offset: Signal<number>) {
    return httpResource<PageDto<QualityFindingDto>>(() => ({
      url: this.apiUrl.url(`/quality/runs/${runId()}/findings`),
      params: { offset: offset(), limit: QUALITY_PAGE_SIZE },
    }));
  }

  profilesResource() {
    return httpResource<QualityProfileDto[]>(() => this.apiUrl.url('/quality/profiles'));
  }

  /** The series a profile can select. */
  timeSeriesResource() {
    return httpResource<TimeSeriesDto[]>(() => this.apiUrl.url('/time-series'));
  }

  /** Creates a profile, or updates the one with the given ID. */
  saveProfile(id: string | null, config: QualityProfileConfigDto) {
    return id
      ? this.http.put<QualityProfileDto>(this.apiUrl.url(`/quality/profiles/${id}`), config)
      : this.http.post<QualityProfileDto>(this.apiUrl.url('/quality/profiles'), config);
  }

  requestRun(profileId: string) {
    return this.http.post<void>(this.apiUrl.url(`/quality/profiles/${profileId}/run`), {});
  }

  exportProfile(id: string) {
    return this.http.get(this.apiUrl.url(`/quality/profiles/${id}/export`), {
      responseType: 'text',
    });
  }

  importProfile(yaml: string) {
    return this.http.post<QualityProfileDto>(this.apiUrl.url('/quality/profiles/import'), yaml, {
      headers: { 'Content-Type': 'application/yaml' },
    });
  }
}
