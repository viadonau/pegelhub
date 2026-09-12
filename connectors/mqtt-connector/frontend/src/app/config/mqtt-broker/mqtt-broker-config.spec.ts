import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MqttBrokerConfigComponent } from './mqtt-broker-config';
import { ConfigService } from '../config.service';
import { MqttBrokerConfig } from '../config.types';

const MOCK_CONFIG: MqttBrokerConfig = {
  broker: { host: 'edis.example.com', port: 8883 },
  clientId: 'test-client',
  qos: 1,
  useTls: true,
  username: 'user',
  password: 'pass',
  delayInterval: 2,
  autoStart: true,
};
describe('MqttBrokerConfigComponent', () => {
  let component: MqttBrokerConfigComponent;
  let fixture: ComponentFixture<MqttBrokerConfigComponent>;
  let configSpy: jasmine.SpyObj<ConfigService>;
  let snackBarSpy: jasmine.SpyObj<MatSnackBar>;

  beforeEach(async () => {
    configSpy = jasmine.createSpyObj('ConfigService', [
      'getMqttBroker',
      'saveMqttBroker',
      'uploadMqttBroker',
    ]);
    snackBarSpy = jasmine.createSpyObj('MatSnackBar', ['open']);
    configSpy.getMqttBroker.and.returnValue(of(MOCK_CONFIG));
    configSpy.saveMqttBroker.and.returnValue(of(undefined));
    configSpy.uploadMqttBroker.and.returnValue(of(undefined));

    await TestBed.configureTestingModule({
      imports: [MqttBrokerConfigComponent],
      providers: [
        { provide: ConfigService, useValue: configSpy },
        { provide: MatSnackBar, useValue: snackBarSpy },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(MqttBrokerConfigComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => expect(component).toBeTruthy());

  describe('ngOnInit()', () => {
    it('should load config on init', () => {
      expect(configSpy.getMqttBroker).toHaveBeenCalledTimes(1);
    });

    it('should populate form from loaded config', () => {
      expect(component['form'].controls.broker.controls.host.value).toBe('edis.example.com');
      expect(component['form'].controls.broker.controls.port.value).toBe(8883);
      expect(component['form'].controls.clientId.value).toBe('test-client');
      expect(component['form'].controls.qos.value).toBe(1);
      expect(component['form'].controls.useTls.value).toBeTrue();
      expect(component['form'].controls.autoStart.value).toBeTrue();
    });

    it('should show error snackbar when load fails', async () => {
      configSpy.getMqttBroker.and.returnValue(throwError(() => new Error()));
      fixture = TestBed.createComponent(MqttBrokerConfigComponent);
      component = fixture.componentInstance;
      fixture.detectChanges();
      expect(snackBarSpy.open).toHaveBeenCalledWith(
        'Laden der Konfiguration fehlgeschlagen.',
        'Schließen',
        {
          duration: 3000,
        },
      );
    });
  });

  describe('save()', () => {
    it('should call saveMqttBroker with form values', () => {
      component['save']();
      expect(configSpy.saveMqttBroker).toHaveBeenCalledTimes(1);
    });

    it('should show success snackbar after save', () => {
      component['save']();
      expect(snackBarSpy.open).toHaveBeenCalledWith('Konfiguration gespeichert.', 'Schließen', {
        duration: 3000,
      });
    });

    it('should show error snackbar when save fails', () => {
      configSpy.saveMqttBroker.and.returnValue(throwError(() => new Error()));
      component['save']();
      expect(snackBarSpy.open).toHaveBeenCalledWith(
        'Speichern der Konfiguration fehlgeschlagen.',
        'Schließen',
        {
          duration: 3000,
        },
      );
    });

    it('should not save when form is invalid', () => {
      component['form'].controls.broker.controls.host.setValue('');
      component['save']();
      expect(configSpy.saveMqttBroker).not.toHaveBeenCalled();
    });
  });

  describe('onYamlUploaded()', () => {
    it('should call uploadMqttBroker with the file', () => {
      const file = new File([''], 'broker.yml');
      component['onYamlUploaded'](file);
      expect(configSpy.uploadMqttBroker).toHaveBeenCalledWith(file);
    });

    it('should show success snackbar after upload', () => {
      component['onYamlUploaded'](new File([''], 'broker.yml'));
      expect(snackBarSpy.open).toHaveBeenCalledWith(
        'YML-Datei erfolgreich hochgeladen.',
        'Schließen',
        {
          duration: 3000,
        },
      );
    });

    it('should show error snackbar when upload fails', () => {
      configSpy.uploadMqttBroker.and.returnValue(throwError(() => new Error()));
      component['onYamlUploaded'](new File([''], 'broker.yml'));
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
