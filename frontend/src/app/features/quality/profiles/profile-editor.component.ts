import { Component, computed, inject, input, OnInit, output, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { ButtonModule } from 'primeng/button';
import { InputTextModule } from 'primeng/inputtext';
import { MultiSelectModule } from 'primeng/multiselect';
import { SelectModule } from 'primeng/select';
import { ToggleSwitchModule } from 'primeng/toggleswitch';

import { MonitoringTimeSeriesSummaryDto } from '../../../core/api/monitoring.dto';
import {
  QualityProfileConfigDto,
  QualityProfileDto,
  TimeSeriesDto,
} from '../../../core/api/quality.dto';
import { PhMessageComponent } from '../../../ui/message/message.component';
import { formatSeconds } from '../quality-format';
import { createProfileForm, profileConfig, profileFormValue } from './profile-form';
import { outputOptions, thresholdUnitSuffix, timeSeriesOptions } from './profile-options';
import { PhRuleCardComponent } from './rule-card.component';

/** Edits a profile, or a new one. It only emits valid configurations; the caller saves them. */
@Component({
  selector: 'ph-profile-editor',
  imports: [
    ButtonModule,
    InputTextModule,
    MultiSelectModule,
    PhMessageComponent,
    PhRuleCardComponent,
    ReactiveFormsModule,
    SelectModule,
    ToggleSwitchModule,
  ],
  templateUrl: './profile-editor.component.html',
  styleUrl: './profile-editor.component.scss',
})
export class PhProfileEditorComponent implements OnInit {
  readonly profile = input<QualityProfileDto | null>(null);
  readonly timeSeries = input.required<readonly TimeSeriesDto[]>();
  /** Makes the options readable, but editing works without it. */
  readonly metadata = input<readonly MonitoringTimeSeriesSummaryDto[]>([]);
  readonly busy = input(false);
  readonly error = input<string | null>(null);
  readonly submitted = output<QualityProfileConfigDto>();
  readonly cancelled = output<void>();

  protected readonly form = createProfileForm(inject(FormBuilder));
  private readonly inputs = toSignal(this.form.controls.inputs.valueChanges, {
    initialValue: this.form.controls.inputs.value,
  });
  private readonly lookback = toSignal(this.form.controls.lookbackSeconds.valueChanges, {
    initialValue: this.form.controls.lookbackSeconds.value,
  });
  private readonly interval = toSignal(this.form.controls.intervalSeconds.valueChanges, {
    initialValue: this.form.controls.intervalSeconds.value,
  });

  protected readonly inputOptions = computed(() =>
    timeSeriesOptions(this.timeSeries(), this.metadata()),
  );
  protected readonly outputOptions = computed(() =>
    outputOptions(this.inputOptions(), this.inputs(), this.profile()?.id ?? null),
  );
  protected readonly unit = computed(() => thresholdUnitSuffix(this.timeSeries(), this.inputs()));
  protected readonly lookbackHint = computed(() => durationHint(this.lookback()));
  protected readonly intervalHint = computed(() => durationHint(this.interval()));

  private readonly invalid = signal(false);
  protected readonly message = computed(() =>
    this.invalid()
      ? 'Bitte Zeitreihen, Zeitfenster und aktivierte Regeln vollständig und gültig ausfüllen.'
      : this.error(),
  );

  ngOnInit(): void {
    const profile = this.profile();
    if (profile) {
      this.form.setValue(profileFormValue(profile.configuration));
    }
  }

  protected submit(): void {
    const config = profileConfig(this.form);
    this.invalid.set(config === null);

    if (config) {
      this.submitted.emit(config);
    } else {
      this.form.markAllAsTouched();
    }
  }
}

/** Longer durations in readable units: "entspricht 20 Min.". */
function durationHint(seconds: number | null): string {
  return seconds !== null && seconds >= 60 ? `entspricht ${formatSeconds(seconds)}` : '';
}
