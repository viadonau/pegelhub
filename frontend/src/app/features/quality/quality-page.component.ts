import { Component, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

import { AuthStateService } from '../../core/auth/auth-state.service';
import { PhPageHeaderComponent } from '../../ui/page/page-header.component';
import { PhPageComponent } from '../../ui/page/page.component';

/** Frame of the QA pages. Monitoring users have only one of them, so they see no tabs. */
@Component({
  selector: 'app-quality-page',
  imports: [PhPageComponent, PhPageHeaderComponent, RouterLink, RouterLinkActive, RouterOutlet],
  templateUrl: './quality-page.component.html',
  styleUrl: './quality-page.component.scss',
})
export class QualityPageComponent {
  protected readonly auth = inject(AuthStateService);
}
