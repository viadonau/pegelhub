import { Component, inject, signal, OnInit } from '@angular/core';
import { ReactiveFormsModule, FormGroup, FormArray, FormControl, Validators } from '@angular/forms';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTabsModule } from '@angular/material/tabs';
import { MatSnackBar } from '@angular/material/snack-bar';
import { ConfigService } from '../config.service';
import { YamlUploadComponent } from '../../shared/yaml-upload/yaml-upload';

@Component({
  selector: 'app-mqtt-topics-config',
  imports: [
    ReactiveFormsModule,
    MatFormFieldModule,
    MatInputModule,
    MatButtonModule,
    MatIconModule,
    MatTabsModule,
    YamlUploadComponent,
  ],
  templateUrl: './mqtt-topics-config.html',
  styleUrl: './mqtt-topics-config.scss',
})
export class MqttTopicsConfigComponent implements OnInit {
  private readonly configService = inject(ConfigService);
  private readonly snackBar = inject(MatSnackBar);

  protected readonly saving = signal(false);
  protected readonly loaded = signal(false);

  protected readonly form = new FormGroup({
    topics: new FormArray<FormControl<string>>([], Validators.required),
  });

  get topics(): FormArray<FormControl<string>> {
    return this.form.controls.topics;
  }

  ngOnInit(): void {
    this.configService.getMqttTopics().subscribe({
      next: (config) => {
        this.loaded.set(true);
        this.topics.clear();
        config.topics.forEach((topic) => this.addTopic(topic));
      },
      error: () =>
        this.snackBar.open('Laden der Konfiguration fehlgeschlagen.', 'Schließen', {
          duration: 3000,
        }),
    });
  }

  protected addTopic(value = ''): void {
    this.topics.push(
      new FormControl(value, { nonNullable: true, validators: Validators.required }),
    );
  }

  protected removeTopic(index: number): void {
    this.topics.removeAt(index);
  }

  protected save(): void {
    if (this.form.invalid || this.saving() || !this.loaded()) return;
    this.saving.set(true);
    this.configService.saveMqttTopics({ topics: this.topics.getRawValue() }).subscribe({
      next: () => {
        this.snackBar.open('Konfiguration gespeichert.', 'Schließen', { duration: 3000 });
        this.saving.set(false);
      },
      error: () => {
        this.snackBar.open('Speichern der Konfiguration fehlgeschlagen.', 'Schließen', {
          duration: 3000,
        });
        this.saving.set(false);
      },
    });
  }

  protected onYamlUploaded(file: File): void {
    if (this.saving()) return;
    this.saving.set(true);
    this.configService.uploadMqttTopics(file).subscribe({
      next: () => {
        this.saving.set(false);
        this.ngOnInit();
        this.snackBar.open('YML-Datei erfolgreich hochgeladen.', 'Schließen', { duration: 3000 });
      },
      error: () => {
        this.saving.set(false);
        this.snackBar.open('Hochladen der YML-Datei fehlgeschlagen.', 'Schließen', {
          duration: 3000,
        });
      },
    });
  }
}
