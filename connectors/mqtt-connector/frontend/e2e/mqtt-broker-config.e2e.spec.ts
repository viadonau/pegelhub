import { test, expect, Page } from '@playwright/test';

const BROKER = {
  broker: { host: 'mqtt.example.com', port: 1883 }, clientId: 'test-client', qos: 1,
  useTls: false, username: 'operator', password: '', delayInterval: 5, autoStart: false,
};

async function signIn(page: Page, admin = true) {
  let nonce = '';
  const issuer = 'http://localhost:4205/oidc/realms/pegelhub';
  await page.route('**/api/auth/config', route => route.fulfill({
    json: { url: 'http://localhost:4205/oidc', realm: 'pegelhub', clientId: 'pegelhub-mqtt-frontend' },
  }));
  // Exercise the real PKCE login bootstrap against a test-only OIDC provider.
  await page.route('**/oidc/**', route => {
    const url = new URL(route.request().url());
    if (url.pathname.endsWith('/auth')) {
      expect(url.searchParams.get('code_challenge_method')).toBe('S256');
      nonce = url.searchParams.get('nonce') ?? '';
      const redirect = new URL(url.searchParams.get('redirect_uri')!);
      redirect.hash = new URLSearchParams({
        code: 'test-code', state: url.searchParams.get('state')!, session_state: 'test-session', iss: issuer,
      }).toString();
      return route.fulfill({ status: 302, headers: { location: redirect.toString() } });
    }
    if (url.pathname.endsWith('/token')) {
      const claims = {
        sub: 'operator', iss: issuer, nonce, aud: 'pegelhub-core-api', azp: 'pegelhub-mqtt-frontend',
        exp: Math.floor(Date.now() / 1000) + 3600, iat: Math.floor(Date.now() / 1000),
        pegelhub_actor_type: 'USER', resource_access: { 'pegelhub-core-api': { roles: admin ? ['system:admin'] : ['measurement:read'] } },
      };
      const token = Buffer.from('{"alg":"RS256"}').toString('base64url') + '.' +
        Buffer.from(JSON.stringify(claims)).toString('base64url') + '.test-signature';
      return route.fulfill({ json: { access_token: token, refresh_token: token, id_token: token, expires_in: 3600, token_type: 'Bearer' } });
    }
    return route.fulfill({ status: 404 });
  });
}

async function navigate(page: Page, name: string) {
  const menu = page.getByRole('button', { name: 'Navigation öffnen' });
  if (await menu.isVisible()) await menu.click();
  await page.getByRole('link', { name, exact: true }).click();
}

test('operator can edit all settings on desktop and mobile', async ({ page }, info) => {
  await signIn(page);
  const failures: string[] = [];
  page.on('pageerror', error => failures.push(error.message));
  let saved: unknown;
  await page.route('**/api/config/mqtt-broker', route => {
    expect(route.request().headers()['authorization']).toMatch(/^Bearer /);
    if (route.request().method() === 'PUT') {
      saved = route.request().postDataJSON();
      return route.fulfill({ status: 200 });
    }
    return route.fulfill({ json: BROKER });
  });
  await page.route('**/api/config/mqtt-topics', route => route.fulfill({ json: { topics: ['edis/station/+'] } }));
  await page.route('**/api/config/mqtt-outbound', route => route.fulfill({ json: { ...BROKER, enabled: true } }));
  await page.route('**/api/config/pegelhub-core', route => route.fulfill({ json: {
    baseUrl: 'http://localhost:8080', authentication: { tokenUrl: 'http://localhost:8082/token', clientId: 'mqtt', clientSecret: '' },
    timeSeriesMappings: { 'edis-series': '00000000-0000-0000-0000-000000000123' },
  } }));
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Eingehender Broker' })).toBeVisible();
  await expect(page.getByLabel('Host', { exact: true })).toHaveValue('mqtt.example.com');
  await page.getByLabel('Host', { exact: true }).fill('updated.example.com');
  await page.getByRole('button', { name: 'Speichern', exact: true }).click();
  await expect(page.getByText('Konfiguration gespeichert.')).toBeVisible();
  expect(saved).toMatchObject({ broker: { host: 'updated.example.com' }, password: '' });

  for (const name of ['Topics', 'Ausgehender Broker', 'PegelHub Core', 'Eingehender Broker']) {
    await navigate(page, name);
    await expect(page.getByRole('heading', { name: name === 'PegelHub Core' ? 'Pegelhub Core' : name, exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Speichern', exact: true })).toBeEnabled();
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  }
  await expect(page.locator('.mat-drawer-backdrop')).not.toBeVisible();
  await page.evaluate(() => document.fonts.ready);
  expect(await page.locator('.topbar img').evaluate((img: HTMLImageElement) => img.naturalWidth)).toBeGreaterThan(0);
  if (await page.getByRole('button', { name: 'Schließen', exact: true }).isVisible()) {
    await page.getByRole('button', { name: 'Schließen', exact: true }).click();
  }
  await page.screenshot({ path: info.outputPath('mqtt-console.png'), fullPage: true, animations: 'disabled' });
  expect(failures).toEqual([]);
});

test('a non-admin cannot open configuration', async ({ page }) => {
  await signIn(page, false);
  let accessed = false;
  await page.route('**/api/config/**', route => { accessed = true; return route.fulfill({ status: 403 }); });
  await page.goto('/');
  await expect(page.getByText('Keine Administrationsberechtigung für den MQTT Connector.')).toBeVisible();
  expect(accessed).toBe(false);
});
