import { Routes } from '@angular/router';

export const routes: Routes = [
  { path: '', redirectTo: 'config/mqtt-broker', pathMatch: 'full' },
  {
    path: 'config/mqtt-broker',
    loadComponent: () =>
      import('./config/mqtt-broker/mqtt-broker-config').then((m) => m.MqttBrokerConfigComponent),
  },
  {
    path: 'config/mqtt-topics',
    loadComponent: () =>
      import('./config/mqtt-topics/mqtt-topics-config').then((m) => m.MqttTopicsConfigComponent),
  },
  {
    path: 'config/mqtt-outbound',
    loadComponent: () =>
      import('./config/mqtt-outbound/mqtt-outbound-config').then(
        (m) => m.MqttOutboundConfigComponent,
      ),
  },
  {
    path: 'config/pegelhub-core',
    loadComponent: () =>
      import('./config/pegelhub-core/pegelhub-core-config').then(
        (m) => m.PegelhubCoreConfigComponent,
      ),
  },
  { path: '**', redirectTo: '' },
];
