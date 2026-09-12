import { inject } from '@angular/core';
import { HttpInterceptorFn } from '@angular/common/http';
import Keycloak from 'keycloak-js';
import { from, switchMap, throwError } from 'rxjs';

export async function initializeAuth(): Promise<Keycloak> {
  const response = await fetch('/api/auth/config', { cache: 'no-store' });
  if (!response.ok) throw new Error('Die Anmeldekonfiguration ist nicht erreichbar.');
  const config: unknown = await response.json();
  if (
    !config ||
    typeof config !== 'object' ||
    !('url' in config) ||
    !('realm' in config) ||
    !('clientId' in config) ||
    typeof config.url !== 'string' ||
    typeof config.realm !== 'string' ||
    typeof config.clientId !== 'string'
  ) {
    throw new Error('Die Anmeldekonfiguration ist ungültig.');
  }
  const keycloak = new Keycloak({
    url: config.url,
    realm: config.realm,
    clientId: config.clientId,
  });
  await keycloak.init({ onLoad: 'login-required', pkceMethod: 'S256', checkLoginIframe: false });
  return keycloak;
}

export const moduleAuthInterceptor: HttpInterceptorFn = (request, next) => {
  const url = new URL(request.url, window.location.origin);
  if (url.origin !== window.location.origin || !url.pathname.startsWith('/api/')) {
    return next(request);
  }
  const keycloak = inject(Keycloak);
  return from(keycloak.updateToken(30)).pipe(
    switchMap(() =>
      keycloak.token
        ? next(request.clone({ setHeaders: { Authorization: `Bearer ${keycloak.token}` } }))
        : throwError(() => new Error('Die Sitzung ist abgelaufen.')),
    ),
  );
};
