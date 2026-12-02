import { Component, input } from '@angular/core';

/** A quiet placeholder for an empty list, inside or instead of a table frame. */
@Component({
  selector: 'ph-empty-state',
  host: {
    class: 'ph-empty-state',
    role: 'status',
  },
  template: `
    <i [class]="'pi ' + icon()" aria-hidden="true"></i>
    <p class="ph-empty-state-title">{{ title() }}</p>
    @if (description(); as text) {
      <p class="ph-empty-state-description">{{ text }}</p>
    }
    <ng-content />
  `,
  styleUrl: './empty-state.component.scss',
})
export class PhEmptyStateComponent {
  readonly title = input.required<string>();
  readonly description = input<string>();
  readonly icon = input('pi-inbox');
}
