import { Component, inject, signal, OnInit } from '@angular/core';
import { ReactiveFormsModule, FormGroup, FormControl, Validators } from '@angular/forms';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatButtonModule } from '@angular/material/button';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatTabsModule } from '@angular/material/tabs';
import { MatSnackBar } from '@angular/material/snack-bar';
import { ConfigService } from '../config.service';
import { YamlUploadComponent } from '../../shared/yaml-upload/yaml-upload';
import { MqttOutboundConfig } from '../config.types';

@Component({
  selector: 'app-mqtt-outbound-config',
  imports: [
    ReactiveFormsModule,
    MatFormFieldModule,
    MatInputModule,
    MatButtonModule,
    MatSlideToggleModule,
    MatTabsModule,
    YamlUploadComponent,
  ],
  templateUrl: './mqtt-outbound-config.html',
  styleUrl: './mqtt-outbound-config.scss',
})
export class MqttOutboundConfigComponent implements OnInit {
  private readonly configService = inject(ConfigService);
  private readonly snackBar = inject(MatSnackBar);

  protected readonly saving = signal(false);
  protected readonly loaded = signal(false);

  protected readonly form = new FormGroup({
    enabled: new FormControl(false),
    broker: new FormGroup({
      host: new FormControl('', Validators.required),
      port: new FormControl<number | null>(null, [
        Validators.required,
        Validators.min(1),
        Validators.max(65535),
      ]),
    }),
    clientId: new FormControl('', Validators.required),
    qos: new FormControl<number | null>(null, [
      Validators.required,
      Validators.min(0),
      Validators.max(2),
    ]),
    useTls: new FormControl(false),
    username: new FormControl(''),
    password: new FormControl(''),
    delayInterval: new FormControl<number | null>(null, [Validators.required, Validators.min(1)]),
  });

  get enabled(): FormControl {
    return this.form.controls.enabled;
  }

  ngOnInit(): void {
    this.configService.getMqttOutbound().subscribe({
      next: (config) => {
        this.form.patchValue(config);
        this.loaded.set(true);
      },
      error: () =>
        this.snackBar.open('Laden der Konfiguration fehlgeschlagen.', 'Schließen', {
          duration: 3000,
        }),
    });
  }

  protected save(): void {
    if (this.form.invalid || this.saving() || !this.loaded()) return;
    this.saving.set(true);
    this.configService
      .saveMqttOutbound(this.form.getRawValue() as unknown as MqttOutboundConfig)
      .subscribe({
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
    this.configService.uploadMqttOutbound(file).subscribe({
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
