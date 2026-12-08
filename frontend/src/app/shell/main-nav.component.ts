import { Component, input } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';

export interface MainNavItem {
  label: string;
  icon: string;
  link: string;
}

/** Primary destinations. With a single destination there is nothing to choose, so nothing renders. */
@Component({
  selector: 'app-main-nav',
  imports: [RouterLink, RouterLinkActive],
  template: `
    @if (items().length > 1) {
      <nav class="ph-main-nav" aria-label="Hauptnavigation">
        @for (item of items(); track item.link) {
          <a [routerLink]="item.link" routerLinkActive="is-active" ariaCurrentWhenActive="page">
            <i [class]="'pi ' + item.icon" aria-hidden="true"></i>
            <span>{{ item.label }}</span>
          </a>
        }
      </nav>
    }
  `,
  styleUrl: './main-nav.component.scss',
})
export class MainNavComponent {
  readonly items = input.required<readonly MainNavItem[]>();
}
