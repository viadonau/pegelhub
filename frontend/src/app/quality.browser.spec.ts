import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { providePrimeNG } from 'primeng/config';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { page } from 'vitest/browser';

import { monitoringCollectionFixture, TEST_RUNTIME_CONFIG } from '../testing/fixtures';
import { App } from './app';
import { routes } from './app.routes';
import { PageDto } from './core/api/page.dto';
import {
  QualityFindingDto,
  QualityProfileConfigDto,
  QualityProfileDto,
  QualityRunDto,
  TimeSeriesDto,
} from './core/api/quality.dto';
import { AuthStateService } from './core/auth/auth-state.service';
import { RUNTIME_CONFIG } from './core/config/runtime-config';
import { ThemeService } from './core/theme/theme.service';
import { ViadonauPreset } from './core/theme/viadonau.preset';

const CONDITIONS = '/api/v1/quality/conditions';
const RUNS = '/api/v1/quality/runs?offset=0&limit=25';
const PROFILES = '/api/v1/quality/profiles';
const STATUS = '/api/v1/quality/status';
const TIME_SERIES = '/api/v1/time-series';
const MONITORING = '/api/v1/monitoring/time-series?latestWithin=365d';

const CONFIG: QualityProfileConfigDto = {
  name: 'Donau QA',
  enabled: false,
  definition: {
    inputs: ['input'],
    rules: { range: null, jumpThreshold: null, frozenSeconds: null, maxDeviation: null },
    lookbackSeconds: 1200,
    intervalSeconds: 60,
    output: null,
  },
};

const RUN: QualityRunDto = {
  id: 'run-1',
  profileId: 'profile',
  profileName: 'Donau QA',
  definition: {
    ...CONFIG.definition,
    inputs: ['series-water-level'],
    rules: { ...CONFIG.definition.rules, range: { min: 0, max: 500 }, jumpThreshold: 20 },
  },
  state: 'FINDINGS',
  startedAt: '2026-11-28T10:00:00Z',
  completedAt: '2026-11-28T10:00:01Z',
  findingCount: 1,
  outputState: 'NONE',
  error: null,
};

const FINDING: QualityFindingDto = {
  rule: 'RANGE',
  timeSeriesIds: ['series-water-level'],
  observedAt: '2026-11-28T09:59:00Z',
  message: 'Messwert außerhalb des Bereichs',
  evidence: { value: 612.5, min: 0, max: 500 },
};

describe('quality routes in Chromium', () => {
  let fixture: ComponentFixture<App>;
  let http: HttpTestingController;

  afterEach(() => {
    vi.useRealTimers();
    http?.verify();
    fixture?.destroy();
    document.documentElement.classList.remove('ph-dark');
    // Drawer masks live on <body> and are removed when their animation ends, which the test
    // iframe does not reliably report; a leftover mask would block clicks in the next test.
    document.querySelectorAll('.p-overlay-mask').forEach((mask) => mask.remove());
    document.body.classList.remove('p-overflow-hidden');
  });

  it('keeps monitoring users away from the profiles page', async () => {
    await render('/quality/profiles', { admin: false });

    expect(TestBed.inject(Router).url).toBe('/forbidden');
    http.expectNone((request) => request.url.startsWith('/api/'));
  });

  it('shows the main navigation only when there is a second destination', async () => {
    await render('/forbidden', { admin: false, monitoring: false });
    expect(document.querySelector('nav[aria-label="Hauptnavigation"]')).toBeNull();
    fixture.destroy();
    TestBed.resetTestingModule();

    await render('/forbidden', { admin: false });
    const nav = page.getByRole('navigation', { name: 'Hauptnavigation' });
    await expect.element(nav.getByRole('link', { name: 'Messreihen' })).toBeVisible();
    await expect.element(nav.getByRole('link', { name: 'Qualität' })).toBeVisible();
  });

  it('shows empty pages and failed refreshes without mobile overflow', async () => {
    await page.viewport(390, 844);
    await render('/quality');
    http.expectOne(CONDITIONS).flush([]);
    http.expectOne(RUNS).flush(pageOf());
    await expect.element(page.getByText('Keine aktiven QA-Profile.')).toBeVisible();
    await expect.element(page.getByText('Noch keine Prüfläufe vorhanden.')).toBeVisible();

    await page.getByRole('button', { name: 'Prüfläufe aktualisieren' }).click();
    http.expectOne(CONDITIONS).flush([]);
    http.expectOne(RUNS).flush({}, { status: 500, statusText: 'Failure' });
    await expect.element(page.getByText('Prüfläufe konnten nicht geladen werden.')).toBeVisible();
    expectNoHorizontalOverflow();
  });

  it('shows the current condition of each profile in dark mobile view', async () => {
    await page.viewport(390, 844);
    await render('/quality');
    document.documentElement.classList.add('ph-dark');
    http.expectOne(CONDITIONS).flush([
      {
        profileId: 'frozen',
        name: 'Donau QA',
        condition: {
          state: 'WARN',
          summary: 'FROZEN: Messwert bleibt unverändert',
          since: '2026-11-28T09:40:00Z',
          evaluatedAt: '2026-11-28T10:14:30Z',
        },
      },
      {
        profileId: 'new',
        name: 'Neues Profil',
        condition: {
          state: 'UNKNOWN',
          summary: 'Noch kein Prüflauf',
          since: null,
          evaluatedAt: null,
        },
      },
    ]);
    http.expectOne(RUNS).flush(pageOf());

    const current = page.getByRole('region', { name: 'Aktueller Zustand' });
    await expect.element(current.getByText('Warnung', { exact: true })).toBeVisible();
    await expect.element(current.getByText('FROZEN: Messwert bleibt unverändert')).toBeVisible();
    await expect.element(current.getByText('Unbekannt', { exact: true })).toBeVisible();
    await expect.element(current.getByText('Noch kein Prüflauf')).toBeVisible();

    await page.screenshot({ path: '__screenshots__/quality-conditions-mobile-dark.png' });
    expectNoHorizontalOverflow();
  });

  it('refreshes itself while it is open', async () => {
    // Only the refresh interval is faked; rendering and HTTP keep real timing.
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] });
    await render('/quality');
    http.expectOne(CONDITIONS).flush([]);
    http.expectOne(RUNS).flush(pageOf());
    await expect.element(page.getByText('Noch keine Prüfläufe vorhanden.')).toBeVisible();

    vi.advanceTimersByTime(30_000);
    (await vi.waitFor(() => http.expectOne(CONDITIONS))).flush([]);
    http.expectOne(RUNS).flush(pageOf(RUN));

    await expect.element(page.getByRole('cell', { name: 'Donau QA' })).toBeVisible();
  });

  it('opens a run with the configuration it evaluated and its findings', async () => {
    await page.viewport(1280, 900);
    await render('/quality', { admin: false });
    http.expectOne(CONDITIONS).flush([]);
    http.expectOne(RUNS).flush(pageOf(RUN));
    // Monitoring users see no tabs: the profiles page is not theirs.
    await expect.element(page.getByRole('link', { name: 'Profile' })).not.toBeInTheDocument();

    await page.getByRole('button', { name: 'Prüflauf öffnen' }).click();
    http.expectOne('/api/v1/quality/runs/run-1/findings?offset=0&limit=25').flush(pageOf(FINDING));
    http.expectOne(MONITORING).flush(monitoringCollectionFixture());

    const detail = page.getByRole('dialog', { name: 'Donau QA' });
    const evaluated = detail.getByRole('region', { name: 'Geprüfte Konfiguration' });
    await expect.element(evaluated.getByText('Wertebereich: 0 bis 500')).toBeVisible();
    await expect.element(evaluated.getByText('Sprung: mehr als 20')).toBeVisible();
    await expect
      .element(evaluated.getByRole('link', { name: 'Hauptpegel · Wien Brigittenau' }))
      .toBeVisible();

    const findings = detail.getByRole('region', { name: 'Befunde' });
    await expect.element(findings.getByText('Messwert außerhalb des Bereichs')).toBeVisible();
    await expect
      .element(findings.getByText('Wert: 612,5 · Minimum: 0 · Maximum: 500'))
      .toBeVisible();
    await expect
      .element(findings.getByRole('link', { name: 'Hauptpegel · Wien Brigittenau' }))
      .toHaveAttribute('href', '/overview/series-water-level');
    await page.screenshot({ path: '__screenshots__/quality-run-detail.png' });

    await page.getByRole('button', { name: 'Schließen' }).click();
    await expect.element(page.getByRole('dialog')).not.toBeInTheDocument();
  });

  it('edits a profile even when its series have no readable names', async () => {
    await page.viewport(1280, 900);
    await render('/quality/profiles');
    flushProfiles(CONFIG, waterLevel());

    await page.getByRole('button', { name: 'Profil bearbeiten', exact: true }).click();
    const name = page.getByRole('textbox', { name: 'Name', exact: true });
    await expect.element(name).toHaveValue('Donau QA');
    await name.fill('Donau Prüfung');
    await page.getByRole('group', { name: 'Sprung', exact: true }).getByRole('switch').click();
    await page.getByRole('button', { name: 'Speichern', exact: true }).click();
    await expect
      .element(
        page.getByText(
          'Bitte Zeitreihen, Zeitfenster und aktivierte Regeln vollständig und gültig ausfüllen.',
        ),
      )
      .toBeVisible();
    http.expectNone((request) => request.method === 'PUT');

    // Zero is a valid threshold.
    await page.getByRole('spinbutton', { name: 'Maximale Änderung' }).fill('0');
    await page.screenshot({ path: '__screenshots__/quality-profile-editor.png' });
    await page.getByRole('button', { name: 'Speichern', exact: true }).click();
    await expectSaved({
      ...CONFIG,
      name: 'Donau Prüfung',
      definition: {
        ...CONFIG.definition,
        rules: { ...CONFIG.definition.rules, jumpThreshold: 0 },
      },
    });
    await expect.element(page.getByText('Profil gespeichert.', { exact: true })).toBeVisible();
  });

  it.each([
    { observedProperty: 'water-level', unit: 'cm', label: 'cm' },
    { observedProperty: 'water-temperature', unit: 'Cel', label: '°C' },
    { observedProperty: 'discharge', unit: 'm3/s', label: 'm³/s' },
  ])('shows $observedProperty thresholds in their canonical unit', async (property) => {
    await page.viewport(390, 844);
    await render('/quality/profiles');
    document.documentElement.classList.add('ph-dark');
    const config: QualityProfileConfigDto = {
      ...CONFIG,
      definition: {
        ...CONFIG.definition,
        rules: {
          range: { min: 0, max: 500 },
          jumpThreshold: 10,
          frozenSeconds: 60,
          maxDeviation: 5,
        },
      },
    };
    flushProfiles(config, { ...waterLevel(), ...property });

    await page.getByRole('button', { name: 'Profil bearbeiten', exact: true }).click();
    for (const label of ['Minimum', 'Maximum', 'Maximale Änderung', 'Maximale Abweichung']) {
      await expect
        .element(
          page.getByRole('spinbutton', { name: `${label} (${property.label})`, exact: true }),
        )
        .toBeVisible();
    }
    expectNoHorizontalOverflow();
    await page
      .getByRole('group', { name: 'Abweichung', exact: true })
      .screenshot({ path: `__screenshots__/quality-${property.observedProperty}-mobile-dark.png` });

    await page.getByRole('button', { name: 'Speichern', exact: true }).click();
    await expectSaved(config);
  });

  function waterLevel(): TimeSeriesDto {
    return {
      id: 'input',
      status: 'active',
      observedProperty: 'water-level',
      unit: 'cm',
      sourceAssignment: { connectorId: 'connector' },
    };
  }

  function pageOf<T>(...items: T[]): PageDto<T> {
    return { items, offset: 0, limit: 25, total: items.length };
  }

  function flushProfiles(configuration: QualityProfileConfigDto, series: TimeSeriesDto): void {
    const profile: QualityProfileDto = {
      id: 'profile',
      configuration,
      nextRunAt: null,
      condition: null,
    };
    http.expectOne(PROFILES).flush([profile]);
    http.expectOne(STATUS).flush({ enabled: false });
    http.expectOne(TIME_SERIES).flush([series]);
    http.expectOne(MONITORING).flush({}, { status: 503, statusText: 'Unavailable' });
  }

  /** Saving closes the editor and reloads what it may have changed. */
  async function expectSaved(config: QualityProfileConfigDto): Promise<void> {
    const save = http.expectOne({ method: 'PUT', url: `${PROFILES}/profile` });
    expect(save.request.body).toEqual(config);
    save.flush({});

    await vi.waitFor(() => {
      http.expectOne(PROFILES).flush([]);
      http.expectOne(TIME_SERIES).flush([]);
    });
    await expect.element(page.getByRole('dialog')).not.toBeInTheDocument();
  }

  function expectNoHorizontalOverflow(): void {
    const { scrollWidth, clientWidth } = document.documentElement;
    expect(scrollWidth).toBeLessThanOrEqual(clientWidth);
  }

  async function render(url: string, { admin = true, monitoring = true } = {}): Promise<void> {
    TestBed.configureTestingModule({
      imports: [App],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        providePrimeNG({
          theme: { preset: ViadonauPreset, options: { darkModeSelector: '.ph-dark' } },
        }),
        provideRouter(routes),
        { provide: RUNTIME_CONFIG, useValue: TEST_RUNTIME_CONFIG },
        {
          provide: AuthStateService,
          useValue: {
            userName: signal('Operator'),
            isAdmin: signal(admin),
            canMonitor: signal(monitoring),
            logout: vi.fn(),
          },
        },
        {
          provide: ThemeService,
          useValue: {
            mode: signal('light'),
            toggleLabel: signal('Theme'),
            toggleIcon: signal('pi pi-moon'),
            toggle: vi.fn(),
          },
        },
      ],
    });

    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(App);
    fixture.detectChanges();

    await TestBed.inject(Router).navigateByUrl(url);
    fixture.detectChanges();
    TestBed.tick();
  }
});
