import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ConfigService } from './config.service';
import {
  MqttBrokerConfig,
  MqttOutboundConfig,
  MqttTopicsConfig,
  PegelhubCoreConfig,
} from './config.types';

const MOCK_BROKER: MqttBrokerConfig = {
  broker: { host: 'localhost', port: 1883 },
  clientId: 'test',
  qos: 1,
  useTls: false,
  username: 'user',
  password: 'pass',
  delayInterval: 2,
  autoStart: true,
};
const MOCK_TOPICS: MqttTopicsConfig = { topics: ['edis/test/+'] };
const MOCK_OUTBOUND: MqttOutboundConfig = {
  enabled: true,
  broker: { host: 'localhost', port: 1883 },
  clientId: 'out',
  qos: 1,
  useTls: false,
  delayInterval: 2,
};
const MOCK_CORE: PegelhubCoreConfig = {
  baseUrl: 'http://localhost:8080',
  authentication: {
    tokenUrl: 'http://localhost:8081/token',
    clientId: 'mqtt',
    clientSecret: 'secret',
  },
  timeSeriesMappings: {
    'edis-series': '00000000-0000-0000-0000-000000000123',
  },
};

describe('ConfigService', () => {
  let service: ConfigService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [ConfigService, provideHttpClient(), provideHttpClientTesting()],
    });
    service = TestBed.inject(ConfigService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('should be created', () => expect(service).toBeTruthy());

  describe('getMqttBroker()', () => {
    it('should GET /api/config/mqtt-broker', () => {
      service.getMqttBroker().subscribe((c) => expect(c).toEqual(MOCK_BROKER));
      http.expectOne('/api/config/mqtt-broker').flush(MOCK_BROKER);
    });
  });

  describe('saveMqttBroker()', () => {
    it('should PUT /api/config/mqtt-broker with the config body', () => {
      service.saveMqttBroker(MOCK_BROKER).subscribe();
      const req = http.expectOne('/api/config/mqtt-broker');
      expect(req.request.method).toBe('PUT');
      expect(req.request.body).toEqual(MOCK_BROKER);
      req.flush(null);
    });
  });

  describe('uploadMqttBroker()', () => {
    it('should POST /api/config/mqtt-broker/upload with FormData', () => {
      service.uploadMqttBroker(new File([''], 'broker.yml')).subscribe();
      const req = http.expectOne('/api/config/mqtt-broker/upload');
      expect(req.request.method).toBe('POST');
      expect(req.request.body instanceof FormData).toBeTrue();
      req.flush(null);
    });
  });

  describe('getMqttTopics()', () => {
    it('should GET /api/config/mqtt-topics', () => {
      service.getMqttTopics().subscribe((c) => expect(c).toEqual(MOCK_TOPICS));
      http.expectOne('/api/config/mqtt-topics').flush(MOCK_TOPICS);
    });
  });

  describe('saveMqttTopics()', () => {
    it('should PUT /api/config/mqtt-topics with the config body', () => {
      service.saveMqttTopics(MOCK_TOPICS).subscribe();
      const req = http.expectOne('/api/config/mqtt-topics');
      expect(req.request.method).toBe('PUT');
      expect(req.request.body).toEqual(MOCK_TOPICS);
      req.flush(null);
    });
  });

  describe('uploadMqttTopics()', () => {
    it('should POST /api/config/mqtt-topics/upload with FormData', () => {
      service.uploadMqttTopics(new File([''], 'topics.yml')).subscribe();
      const req = http.expectOne('/api/config/mqtt-topics/upload');
      expect(req.request.method).toBe('POST');
      expect(req.request.body instanceof FormData).toBeTrue();
      req.flush(null);
    });
  });

  describe('getMqttOutbound()', () => {
    it('should GET /api/config/mqtt-outbound', () => {
      service.getMqttOutbound().subscribe((c) => expect(c).toEqual(MOCK_OUTBOUND));
      http.expectOne('/api/config/mqtt-outbound').flush(MOCK_OUTBOUND);
    });
  });

  describe('saveMqttOutbound()', () => {
    it('should PUT /api/config/mqtt-outbound with the config body', () => {
      service.saveMqttOutbound(MOCK_OUTBOUND).subscribe();
      const req = http.expectOne('/api/config/mqtt-outbound');
      expect(req.request.method).toBe('PUT');
      expect(req.request.body).toEqual(MOCK_OUTBOUND);
      req.flush(null);
    });
  });

  describe('uploadMqttOutbound()', () => {
    it('should POST /api/config/mqtt-outbound/upload with FormData', () => {
      service.uploadMqttOutbound(new File([''], 'outbound.yml')).subscribe();
      const req = http.expectOne('/api/config/mqtt-outbound/upload');
      expect(req.request.method).toBe('POST');
      expect(req.request.body instanceof FormData).toBeTrue();
      req.flush(null);
    });
  });

  describe('getPegelhubCore()', () => {
    it('should GET /api/config/pegelhub-core', () => {
      service.getPegelhubCore().subscribe((c) => expect(c).toEqual(MOCK_CORE));
      http.expectOne('/api/config/pegelhub-core').flush(MOCK_CORE);
    });
  });

  describe('savePegelhubCore()', () => {
    it('should PUT /api/config/pegelhub-core with the config body', () => {
      service.savePegelhubCore(MOCK_CORE).subscribe();
      const req = http.expectOne('/api/config/pegelhub-core');
      expect(req.request.method).toBe('PUT');
      expect(req.request.body).toEqual(MOCK_CORE);
      req.flush(null);
    });
  });

  describe('uploadPegelhubCore()', () => {
    it('should POST /api/config/pegelhub-core/upload with FormData', () => {
      service.uploadPegelhubCore(new File([''], 'core.yml')).subscribe();
      const req = http.expectOne('/api/config/pegelhub-core/upload');
      expect(req.request.method).toBe('POST');
      expect(req.request.body instanceof FormData).toBeTrue();
      req.flush(null);
    });
  });
});
