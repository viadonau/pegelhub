import { Component, input, output, ViewEncapsulation } from '@angular/core';
import { DrawerModule } from 'primeng/drawer';

/**
 * A modal panel from the right for details and editors. The caller decides what to render inside,
 * typically behind an `@if`, so closed panels create nothing. It is announced as a modal dialog
 * named after its heading (the drawer's default role is "complementary").
 */
@Component({
  selector: 'ph-side-panel',
  imports: [DrawerModule],
  encapsulation: ViewEncapsulation.None,
  template: `
    <p-drawer
      [visible]="open()"
      (visibleChange)="$event || closed.emit()"
      position="right"
      [header]="heading()"
      [modal]="true"
      [blockScroll]="true"
      ariaCloseLabel="Schließen"
      styleClass="ph-side-panel"
      [style]="{ width: width() }"
      [pt]="{ root: { role: 'dialog', 'aria-modal': 'true', 'aria-label': heading() } }"
    >
      <ng-content />
    </p-drawer>
  `,
  styleUrl: './side-panel.component.scss',
})
export class PhSidePanelComponent {
  readonly open = input(false);
  readonly heading = input.required<string>();
  readonly width = input('min(40rem, 100vw)');
  readonly closed = output<void>();
}
