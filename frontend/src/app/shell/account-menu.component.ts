import { Component, computed, inject } from '@angular/core';
import { ButtonModule } from 'primeng/button';
import { TooltipModule } from 'primeng/tooltip';

import { AuthStateService } from '../core/auth/auth-state.service';

@Component({
  selector: 'app-account-menu',
  imports: [ButtonModule, TooltipModule],
  template: `
    <div class="ph-account" role="group" [attr.aria-label]="'Angemeldet als ' + auth.userName()">
      <span class="ph-account-avatar" aria-hidden="true">{{ initials() }}</span>
      <span class="ph-account-name" [title]="auth.userName()">{{ auth.userName() }}</span>
      <span class="ph-account-divider" aria-hidden="true"></span>
      <p-button
        class="ph-account-sign-out"
        [text]="true"
        icon="pi pi-sign-out"
        severity="secondary"
        ariaLabel="Abmelden"
        pTooltip="Abmelden"
        tooltipPosition="bottom"
        (onClick)="logout()"
      />
    </div>
  `,
  styleUrl: './account-menu.component.scss',
})
export class AccountMenuComponent {
  protected readonly auth = inject(AuthStateService);
  protected readonly initials = computed(() => initials(this.auth.userName()));

  protected logout(): void {
    void this.auth.logout();
  }
}

function initials(name: string): string {
  const parts = name.trim().split(/\s+/).filter(Boolean);

  if (parts.length === 0) {
    return '?';
  }

  const first = parts[0]?.[0] ?? '';
  const last = parts.length > 1 ? (parts.at(-1)?.[0] ?? '') : '';

  return `${first}${last}`.toLocaleUpperCase('de-AT');
}
