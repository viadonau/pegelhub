import { bootstrapApplication } from '@angular/platform-browser';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import Keycloak from 'keycloak-js';
import { appConfig } from './app/app.config';
import { initializeAuth, moduleAuthInterceptor } from './app/auth';

async function start(): Promise<void> {
  const keycloak = await initializeAuth();
  if (
    !keycloak.hasResourceRole('system:admin', 'pegelhub-core-api') ||
    keycloak.tokenParsed?.['pegelhub_actor_type'] !== 'USER'
  ) {
    const root = document.querySelector('app-root');
    if (root) {
      const message = document.createElement('p');
      message.textContent = 'Keine Administrationsberechtigung für den MQTT Connector.';
      const logout = document.createElement('button');
      logout.textContent = 'Abmelden';
      logout.onclick = () => void keycloak.logout({ redirectUri: window.location.origin });
      root.replaceChildren(message, logout);
    }
    return;
  }
  const { App } = await import('./app/app');
  await bootstrapApplication(App, {
    providers: [
      ...appConfig.providers,
      { provide: Keycloak, useValue: keycloak },
      provideHttpClient(withInterceptors([moduleAuthInterceptor])),
    ],
  });
}

void start().catch(() => {
  const root = document.querySelector('app-root');
  if (root) root.textContent = 'PegelHub ist nicht erreichbar. Bitte laden Sie die Seite erneut.';
});
