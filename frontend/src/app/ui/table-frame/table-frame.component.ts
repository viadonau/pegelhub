import { Component, ViewEncapsulation } from '@angular/core';

/**
 * Frames a native table in the same visual language as the data grid. Narrow frames stack each
 * row into a card; cells then show their `data-label` in front of the value.
 *
 * Cell classes: `ph-cell-primary` (row title), `ph-cell-muted`, `ph-cell-numeric`, `ph-cell-nowrap`
 * and `ph-cell-actions` (trailing buttons). Rows with `is-interactive` show a pointer.
 */
@Component({
  selector: 'ph-table-frame',
  encapsulation: ViewEncapsulation.None,
  host: {
    class: 'ph-table-frame',
  },
  template: '<ng-content />',
  styleUrl: './table-frame.component.scss',
})
export class PhTableFrameComponent {}
