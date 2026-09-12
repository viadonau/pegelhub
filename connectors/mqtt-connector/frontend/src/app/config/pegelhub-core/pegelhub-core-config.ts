import { Component, inject, signal, OnInit } from '@angular/core';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTabsModule } from '@angular/material/tabs';
import { YamlUploadComponent } from '../../shared/yaml-upload/yaml-upload';
import { ConfigService } from '../config.service';

type MappingForm = FormGroup<{
  externalId: FormControl<string>;
  coreId: FormControl<string>;
}>;

@Component({
  selector: 'app-pegelhub-core-config',
  imports: [
    ReactiveFormsModule,
    MatFormFieldModule,
    MatInputModule,
    MatButtonModule,
    MatIconModule,
    MatTabsModule,
    YamlUploadComponent,
  ],
  templateUrl: './pegelhub-core-config.html',
  styleUrl: './pegelhub-core-config.scss',
})
export class PegelhubCoreConfigComponent implements OnInit {
  private readonly configService = inject(ConfigService);
  private readonly snackBar = inject(MatSnackBar);

  protected readonly saving = signal(false);
  protected readonly loaded = signal(false);
  protected readonly form = new FormGroup({
    baseUrl: new FormControl('', { nonNullable: true, validators: Validators.required }),
    authentication: new FormGroup({
      tokenUrl: new FormControl('', { nonNullable: true, validators: Validators.required }),
      clientId: new FormControl('', { nonNullable: true, validators: Validators.required }),
      clientSecret: new FormControl('', { nonNullable: true }),
    }),
    mappings: new FormArray<MappingForm>([]),
  });

  protected get mappings(): FormArray<MappingForm> {
    return this.form.controls.mappings;
  }

  ngOnInit(): void {
    this.configService.getPegelhubCore().subscribe({
      next: (config) => {
        this.loaded.set(true);
        this.mappings.clear();
        this.form.patchValue({
          baseUrl: config.baseUrl,
          authentication: config.authentication,
        });
        Object.entries(config.timeSeriesMappings ?? {}).forEach(([externalId, coreId]) =>
          this.addMapping(externalId, coreId),
        );
      },
      error: () =>
        this.snackBar.open('Laden der Konfiguration fehlgeschlagen.', 'Schließen', {
          duration: 3000,
        }),
    });
  }

  protected addMapping(externalId = '', coreId = ''): void {
    this.mappings.push(
      new FormGroup({
        externalId: new FormControl(externalId, {
          nonNullable: true,
          validators: Validators.required,
        }),
        coreId: new FormControl(coreId, {
          nonNullable: true,
          validators: [
            Validators.required,
            Validators.pattern(/^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i),
          ],
        }),
      }),
    );
  }

  protected removeMapping(index: number): void {
    this.mappings.removeAt(index);
  }

  protected mappingIdsUnique(): boolean {
    const ids = this.mappings.getRawValue().map((row) => row.externalId.trim());
    return new Set(ids).size === ids.length;
  }

  protected save(): void {
    if (
      this.form.invalid ||
      this.mappings.length === 0 ||
      !this.mappingIdsUnique() ||
      this.saving() ||
      !this.loaded()
    )
      return;
    this.saving.set(true);
    const values = this.form.getRawValue();
    const timeSeriesMappings = Object.fromEntries(
      values.mappings.map(({ externalId, coreId }) => [externalId.trim(), coreId.trim()]),
    );

    this.configService
      .savePegelhubCore({
        baseUrl: values.baseUrl,
        authentication: values.authentication,
        timeSeriesMappings,
      })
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
    this.configService.uploadPegelhubCore(file).subscribe({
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
