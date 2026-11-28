import { Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ButtonModule } from 'primeng/button';
import { TooltipModule } from 'primeng/tooltip';

import { AuthStateService } from '../core/auth/auth-state.service';
import { ThemeService } from '../core/theme/theme.service';
import { AccountMenuComponent } from './account-menu.component';
import { MainNavComponent, MainNavItem } from './main-nav.component';

const TIME_SERIES: MainNavItem = { label: 'Messreihen', icon: 'pi-chart-line', link: '/overview' };
const QUALITY: MainNavItem = { label: 'Qualität', icon: 'pi-verified', link: '/quality' };

@Component({
  selector: 'app-header',
  imports: [AccountMenuComponent, ButtonModule, MainNavComponent, RouterLink, TooltipModule],
  templateUrl: './app-header.component.html',
  styleUrl: './app-header.component.scss',
})
export class AppHeaderComponent {
  private readonly auth = inject(AuthStateService);
  protected readonly theme = inject(ThemeService);
  protected readonly navItems = computed(() =>
    this.auth.canMonitor() ? [TIME_SERIES, QUALITY] : [TIME_SERIES],
  );
}
