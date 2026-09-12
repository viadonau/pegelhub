import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MqttTopicsConfigComponent } from './mqtt-topics-config';
import { ConfigService } from '../config.service';

describe('MqttTopicsConfigComponent', () => {
  let component: MqttTopicsConfigComponent;
  let fixture: ComponentFixture<MqttTopicsConfigComponent>;
  let configSpy: jasmine.SpyObj<ConfigService>;
  let snackBarSpy: jasmine.SpyObj<MatSnackBar>;

  beforeEach(async () => {
    configSpy = jasmine.createSpyObj('ConfigService', [
      'getMqttTopics',
      'saveMqttTopics',
      'uploadMqttTopics',
    ]);
    snackBarSpy = jasmine.createSpyObj('MatSnackBar', ['open']);
    configSpy.getMqttTopics.and.returnValue(of({ topics: ['edis/test/+', 'edis/other/+'] }));
    configSpy.saveMqttTopics.and.returnValue(of(undefined));
    configSpy.uploadMqttTopics.and.returnValue(of(undefined));

    await TestBed.configureTestingModule({
      imports: [MqttTopicsConfigComponent],
      providers: [
        { provide: ConfigService, useValue: configSpy },
        { provide: MatSnackBar, useValue: snackBarSpy },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(MqttTopicsConfigComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => expect(component).toBeTruthy());

  describe('ngOnInit()', () => {
    it('should load topics on init', () => {
      expect(configSpy.getMqttTopics).toHaveBeenCalledTimes(1);
    });

    it('should populate topic controls from loaded config', () => {
      expect(component.topics.length).toBe(2);
      expect(component.topics.at(0).value).toBe('edis/test/+');
      expect(component.topics.at(1).value).toBe('edis/other/+');
    });
  });

  describe('addTopic()', () => {
    it('should add a new empty topic control', () => {
      const before = component.topics.length;
      component['addTopic']();
      expect(component.topics.length).toBe(before + 1);
      expect(component.topics.at(before).value).toBe('');
    });

    it('should add a topic control pre-filled with the given value', () => {
      component['addTopic']('edis/new/+');
      expect(component.topics.at(component.topics.length - 1).value).toBe('edis/new/+');
    });
  });

  describe('removeTopic()', () => {
    it('should remove the topic at the given index', () => {
      component['removeTopic'](0);
      expect(component.topics.length).toBe(1);
      expect(component.topics.at(0).value).toBe('edis/other/+');
    });
  });

  describe('save()', () => {
    it('should call saveMqttTopics with topic values', () => {
      component['save']();
      expect(configSpy.saveMqttTopics).toHaveBeenCalledWith({
        topics: ['edis/test/+', 'edis/other/+'],
      });
    });

    it('should show success snackbar after save', () => {
      component['save']();
      expect(snackBarSpy.open).toHaveBeenCalledWith('Konfiguration gespeichert.', 'Schließen', {
        duration: 3000,
      });
    });

    it('should show error snackbar when save fails', () => {
      configSpy.saveMqttTopics.and.returnValue(throwError(() => new Error()));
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
      component['addTopic']('');
      component['save']();
      expect(configSpy.saveMqttTopics).not.toHaveBeenCalled();
    });
  });

  describe('onYamlUploaded()', () => {
    it('should call uploadMqttTopics with the file', () => {
      const file = new File([''], 'topics.yml');
      component['onYamlUploaded'](file);
      expect(configSpy.uploadMqttTopics).toHaveBeenCalledWith(file);
    });

    it('should show error snackbar when upload fails', () => {
      configSpy.uploadMqttTopics.and.returnValue(throwError(() => new Error()));
      component['onYamlUploaded'](new File([''], 'topics.yml'));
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
