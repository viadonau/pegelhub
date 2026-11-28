import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';

/** Links to time series; a series without a known name shows a short ID. */
@Component({
  selector: 'ph-series-links',
  imports: [RouterLink],
  template: `
    @for (id of ids(); track id) {
      <a [routerLink]="['/overview', id]">
        <i class="pi pi-chart-line" aria-hidden="true"></i>
        {{ names().get(id) ?? 'Messreihe ' + id.slice(0, 8) }}
      </a>
    }
  `,
  styleUrl: './series-links.component.scss',
})
export class PhSeriesLinksComponent {
  readonly ids = input.required<readonly string[]>();
  readonly names = input.required<ReadonlyMap<string, string>>();
}
