import { ComponentFixture, TestBed } from '@angular/core/testing';
import { YamlUploadComponent } from './yaml-upload';

function makeChangeEvent(fileName: string, content = 'key: value'): Event {
  const file = new File([content], fileName);
  const input = document.createElement('input');
  Object.defineProperty(input, 'files', { value: [file] });
  return { target: input } as unknown as Event;
}

describe('YamlUploadComponent', () => {
  let component: YamlUploadComponent;
  let fixture: ComponentFixture<YamlUploadComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [YamlUploadComponent],
    }).compileComponents();

    fixture = TestBed.createComponent(YamlUploadComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  describe('onFileChange()', () => {
    it('should set error for non-yaml extension', () => {
      component['onFileChange'](makeChangeEvent('config.json'));
      expect(component['error']()).toBe('Nur .yml- oder .yaml-Dateien sind erlaubt.');
      expect(component['selectedFile']()).toBeNull();
    });

    it('should accept .yml files', () => {
      component['onFileChange'](makeChangeEvent('broker.yml'));
      expect(component['error']()).toBeNull();
      expect(component['selectedFile']()).not.toBeNull();
    });

    it('should accept .yaml files', () => {
      component['onFileChange'](makeChangeEvent('broker.yaml'));
      expect(component['error']()).toBeNull();
      expect(component['selectedFile']()).not.toBeNull();
    });

    it('should clear previous error when a valid file is selected', () => {
      component['onFileChange'](makeChangeEvent('bad.txt'));
      expect(component['error']()).not.toBeNull();
      component['onFileChange'](makeChangeEvent('good.yml'));
      expect(component['error']()).toBeNull();
    });

    it('should populate preview via FileReader', () => {
      const content = 'mqtt:\n  host: localhost';
      spyOn(FileReader.prototype, 'readAsText').and.callFake(function (this: FileReader) {
        Object.defineProperty(this, 'result', { value: content });
        this.onload!({} as ProgressEvent<FileReader>);
      });
      component['onFileChange'](makeChangeEvent('broker.yml', content));
      expect(component['preview']()).toBe(content);
    });
  });

  describe('confirm()', () => {
    it('should emit the selected file', () => {
      const file = new File(['content'], 'broker.yml');
      component['selectedFile'].set(file);
      let emitted: File | undefined;
      component.fileSelected.subscribe((f: File) => (emitted = f));
      component['confirm']();
      expect(emitted).toBe(file);
    });

    it('should not emit when no file is selected', () => {
      let emitted = false;
      component.fileSelected.subscribe(() => (emitted = true));
      component['confirm']();
      expect(emitted).toBeFalse();
    });
  });

  describe('reset()', () => {
    it('should clear file, preview and error', () => {
      component['selectedFile'].set(new File([''], 'broker.yml'));
      component['preview'].set('some content');
      component['error'].set('some error');
      component['reset']();
      expect(component['selectedFile']()).toBeNull();
      expect(component['preview']()).toBeNull();
      expect(component['error']()).toBeNull();
    });
  });
});
