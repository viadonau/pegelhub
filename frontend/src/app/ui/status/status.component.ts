import { Component, input } from '@angular/core';

export type PhStatusTone = 'success' | 'warn' | 'danger' | 'neutral';

/** A coloured dot with a short label. Callers map their values to a tone. */
@Component({
  selector: 'ph-status',
  host: {
    class: 'ph-status',
    '[attr.data-tone]': 'tone()',
  },
  template: `<span class="ph-status-dot" aria-hidden="true"></span><span>{{ label() }}</span>`,
  styleUrl: './status.component.scss',
})
export class PhStatusComponent {
  readonly label = input.required<string>();
  readonly tone = input<PhStatusTone>('neutral');
}
