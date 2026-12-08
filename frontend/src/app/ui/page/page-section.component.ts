import { Component, input } from '@angular/core';

import { PhContentStateComponent } from '../content-state/content-state.component';

@Component({
  selector: 'ph-page-section',
  imports: [PhContentStateComponent],
  templateUrl: './page-section.component.html',
  styleUrl: './page-section.component.scss',
})
export class PhPageSectionComponent {
  /** Optional visible title; actions projected with `ph-section-actions` sit beside it. */
  readonly heading = input<string>();
  readonly ariaLabel = input<string>();
  readonly loading = input(false);
  readonly error = input<string | null | undefined>(null);
}
