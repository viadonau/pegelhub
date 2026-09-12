import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MqttOutboundConfigComponent } from './mqtt-outbound-config';
import { ConfigService } from '../config.service';
import { MqttOutboundConfig } from '../config.types';

const MOCK_CONFIG: MqttOutboundConfig = {
  enabled: true,
  broker: { host: 'localhost', port: 1883 },
  clientId: 'out-client',
  qos: 1,
  useTls: false,
  delayInterval: 2,
};

describe('MqttOutboundConfigComponent', () => {
  let component: MqttOutboundConfigComponent;
  let fixture: ComponentFixture<MqttOutboundConfigComponent>;
  let configSpy: jasmine.SpyObj<ConfigService>;
  let snackBarSpy: jasmine.SpyObj<MatSnackBar>;

  beforeEach(async () => {
    configSpy = jasmine.createSpyObj('ConfigService', [
      'getMqttOutbound',
      'saveMqttOutbound',
      'uploadMqttOutbound',
    ]);
    snackBarSpy = jasmine.createSpyObj('MatSnackBar', ['open']);
    configSpy.getMqttOutbound.and.returnValue(of(MOCK_CONFIG));
    configSpy.saveMqttOutbound.and.returnValue(of(undefined));
    configSpy.uploadMqttOutbound.and.returnValue(of(undefined));

    await TestBed.configureTestingModule({
      imports: [MqttOutboundConfigComponent],
      providers: [
        { provide: ConfigService, useValue: configSpy },
        { provide: MatSnackBar, useValue: snackBarSpy },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(MqttOutboundConfigComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => expect(component).toBeTruthy());

  describe('ngOnInit()', () => {
    it('should load config on init', () => {
      expect(configSpy.getMqttOutbound).toHaveBeenCalledTimes(1);
    });

    it('should populate form from loaded config', () => {
      expect(component['form'].controls.enabled.value).toBeTrue();
      expect(component['form'].controls.broker.controls.host.value).toBe('localhost');
      expect(component['form'].controls.broker.controls.port.value).toBe(1883);
      expect(component['form'].controls.clientId.value).toBe('out-client');
    });
  });

  describe('save()', () => {
    it('should call saveMqttOutbound with form values', () => {
      component['save']();
      expect(configSpy.saveMqttOutbound).toHaveBeenCalledTimes(1);
    });

    it('should show success snackbar after save', () => {
      component['save']();
      expect(snackBarSpy.open).toHaveBeenCalledWith('Konfiguration gespeichert.', 'Schließen', {
        duration: 3000,
      });
    });

    it('should show error snackbar when save fails', () => {
      configSpy.saveMqttOutbound.and.returnValue(throwError(() => new Error()));
      component['save']();
      expect(snackBarSpy.open).toHaveBeenCalledWith(
        'Speichern der Konfiguration fehlgeschlagen.',
        'Schließen',
        {
          duration: 3000,
        },
      );
    });
  });

  describe('onYamlUploaded()', () => {
    it('should call uploadMqttOutbound with the file', () => {
      const file = new File([''], 'outbound.yml');
      component['onYamlUploaded'](file);
      expect(configSpy.uploadMqttOutbound).toHaveBeenCalledWith(file);
    });

    it('should show error snackbar when upload fails', () => {
      configSpy.uploadMqttOutbound.and.returnValue(throwError(() => new Error()));
      component['onYamlUploaded'](new File([''], 'outbound.yml'));
      expect(snackBarSpy.open).toHaveBeenCalledWith(
        'Hochladen der YML-Datei fehlgeschlagen.',
        'Schließen',
        {
          duration: 3000,
        },
      );
    });
  });
});
