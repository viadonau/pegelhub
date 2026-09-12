import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { MatSnackBar } from '@angular/material/snack-bar';
import { PegelhubCoreConfigComponent } from './pegelhub-core-config';
import { ConfigService } from '../config.service';
import { PegelhubCoreConfig } from '../config.types';

const MOCK_CONFIG: PegelhubCoreConfig = {
  baseUrl: 'http://localhost:8080',
  authentication: {
    tokenUrl: 'http://localhost:8081/token',
    clientId: 'mqtt',
    clientSecret: 'secret-key',
  },
  timeSeriesMappings: {
    'edis-series': '00000000-0000-0000-0000-000000000123',
  },
};

describe('PegelhubCoreConfigComponent', () => {
  let component: PegelhubCoreConfigComponent;
  let fixture: ComponentFixture<PegelhubCoreConfigComponent>;
  let configSpy: jasmine.SpyObj<ConfigService>;
  let snackBarSpy: jasmine.SpyObj<MatSnackBar>;

  beforeEach(async () => {
    configSpy = jasmine.createSpyObj('ConfigService', [
      'getPegelhubCore',
      'savePegelhubCore',
      'uploadPegelhubCore',
    ]);
    snackBarSpy = jasmine.createSpyObj('MatSnackBar', ['open']);
    configSpy.getPegelhubCore.and.returnValue(of(MOCK_CONFIG));
    configSpy.savePegelhubCore.and.returnValue(of(undefined));
    configSpy.uploadPegelhubCore.and.returnValue(of(undefined));

    await TestBed.configureTestingModule({
      imports: [PegelhubCoreConfigComponent],
      providers: [
        { provide: ConfigService, useValue: configSpy },
        { provide: MatSnackBar, useValue: snackBarSpy },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(PegelhubCoreConfigComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => expect(component).toBeTruthy());

  describe('ngOnInit()', () => {
    it('should load config on init', () => {
      expect(configSpy.getPegelhubCore).toHaveBeenCalledTimes(1);
    });

    it('should populate form from loaded config', () => {
      expect(component['form'].controls.baseUrl.value).toBe('http://localhost:8080');
      expect(component['form'].controls.authentication.controls.clientId.value).toBe('mqtt');
      expect(component['mappings'].length).toBe(1);
    });
  });

  describe('save()', () => {
    it('should call savePegelhubCore with form values', () => {
      component['save']();
      expect(configSpy.savePegelhubCore).toHaveBeenCalledTimes(1);
    });

    it('should show success snackbar after save', () => {
      component['save']();
      expect(snackBarSpy.open).toHaveBeenCalledWith('Konfiguration gespeichert.', 'Schließen', {
        duration: 3000,
      });
    });

    it('should show error snackbar when save fails', () => {
      configSpy.savePegelhubCore.and.returnValue(throwError(() => new Error()));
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
      component['form'].controls.baseUrl.setValue('');
      component['save']();
      expect(configSpy.savePegelhubCore).not.toHaveBeenCalled();
    });
  });

  describe('onYamlUploaded()', () => {
    it('should call uploadPegelhubCore with the file', () => {
      const file = new File([''], 'core.yml');
      component['onYamlUploaded'](file);
      expect(configSpy.uploadPegelhubCore).toHaveBeenCalledWith(file);
    });

    it('should show error snackbar when upload fails', () => {
      configSpy.uploadPegelhubCore.and.returnValue(throwError(() => new Error()));
      component['onYamlUploaded'](new File([''], 'core.yml'));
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
