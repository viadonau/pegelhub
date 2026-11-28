import { Routes } from '@angular/router';

import { adminGuard, monitoringGuard } from './core/auth/role.guard';
import { ErrorPageComponent } from './features/error/error-page.component';
import { AppShellComponent } from './shell/app-shell.component';

export const routes: Routes = [
  {
    path: '',
    component: AppShellComponent,
    children: [
      {
        path: '',
        pathMatch: 'full',
        redirectTo: 'overview',
      },
      {
        path: 'overview',
        title: 'Messreihen · PegelHub',
        loadComponent: () =>
          import('./features/time-series-overview/time-series-overview.component').then(
            (module) => module.TimeSeriesOverviewComponent,
          ),
      },
      {
        path: 'overview/:timeSeriesId',
        title: 'Messreihe · PegelHub',
        loadComponent: () =>
          import('./features/time-series-detail/time-series-detail.component').then(
            (module) => module.TimeSeriesDetailComponent,
          ),
      },
      {
        path: 'quality',
        canActivate: [monitoringGuard],
        loadComponent: () =>
          import('./features/quality/quality-page.component').then(
            (module) => module.QualityPageComponent,
          ),
        children: [
          {
            path: '',
            title: 'Qualität · PegelHub',
            loadComponent: () =>
              import('./features/quality/overview/quality-overview.component').then(
                (module) => module.QualityOverviewComponent,
              ),
          },
          {
            path: 'profiles',
            title: 'QA-Profile · PegelHub',
            canActivate: [adminGuard],
            loadComponent: () =>
              import('./features/quality/profiles/quality-profiles.component').then(
                (module) => module.QualityProfilesComponent,
              ),
          },
        ],
      },
      {
        path: 'forbidden',
        component: ErrorPageComponent,
        title: 'Zugriff nicht möglich · PegelHub',
      },
    ],
  },
  {
    path: '**',
    redirectTo: '',
  },
];
