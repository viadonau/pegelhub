import { Component, computed, input, output } from '@angular/core';
import { ButtonModule } from 'primeng/button';

/** Offset paging for server-side lists. Renders nothing while everything fits on one page. */
@Component({
  selector: 'ph-pager',
  imports: [ButtonModule],
  host: {
    class: 'ph-pager',
    '[hidden]': 'total() <= limit()',
  },
  template: `
    <span class="ph-pager-range">{{ range() }}</span>
    <p-button
      icon="pi pi-chevron-left"
      [text]="true"
      severity="secondary"
      ariaLabel="Vorherige Seite"
      [disabled]="disabled() || offset() === 0"
      (onClick)="pageChange.emit(offset() - limit())"
    />
    <p-button
      icon="pi pi-chevron-right"
      [text]="true"
      severity="secondary"
      ariaLabel="Nächste Seite"
      [disabled]="disabled() || offset() + limit() >= total()"
      (onClick)="pageChange.emit(offset() + limit())"
    />
  `,
  styleUrl: './pager.component.scss',
})
export class PhPagerComponent {
  readonly offset = input.required<number>();
  readonly limit = input.required<number>();
  readonly total = input.required<number>();
  readonly disabled = input(false);
  readonly pageChange = output<number>();

  protected readonly range = computed(
    () =>
      `${this.offset() + 1}–${Math.min(this.offset() + this.limit(), this.total())} von ${this.total()}`,
  );
}
