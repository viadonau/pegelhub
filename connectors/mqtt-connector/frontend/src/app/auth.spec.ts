import { TestBed } from '@angular/core/testing';
import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import Keycloak from 'keycloak-js';
import { moduleAuthInterceptor } from './auth';

describe('MQTT authentication', () => {
  let http: HttpClient;
  let requests: HttpTestingController;
  let keycloak: { token: string | undefined; updateToken: jasmine.Spy };

  beforeEach(() => {
    keycloak = { token: 'access-token', updateToken: jasmine.createSpy().and.resolveTo(false) };
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([moduleAuthInterceptor])),
        provideHttpClientTesting(),
        { provide: Keycloak, useValue: keycloak },
      ],
    });
    http = TestBed.inject(HttpClient);
    requests = TestBed.inject(HttpTestingController);
  });
  afterEach(() => requests.verify());

  it('refreshes and attaches credentials to the local API only', async () => {
    http.get('/api/config/mqtt-broker').subscribe();
    await Promise.resolve();
    const local = requests.expectOne('/api/config/mqtt-broker');
    expect(local.request.headers.get('Authorization')).toBe('Bearer access-token');
    local.flush({});
    http.get('https://other.example/api/config/mqtt-broker').subscribe();
    const external = requests.expectOne('https://other.example/api/config/mqtt-broker');
    expect(external.request.headers.has('Authorization')).toBeFalse();
    external.flush({});
    expect(keycloak.updateToken).toHaveBeenCalledTimes(1);
  });

  it('fails closed when refreshing the session fails', async () => {
    keycloak.updateToken.and.rejectWith(new Error('Expired'));
    const error = jasmine.createSpy();
    http.get('/api/config/mqtt-broker').subscribe({ error });
    await Promise.resolve();
    expect(error).toHaveBeenCalled();
    requests.expectNone('/api/config/mqtt-broker');
  });
});
