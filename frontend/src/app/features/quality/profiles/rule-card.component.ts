import { Component, input } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { ToggleSwitchModule } from 'primeng/toggleswitch';

let nextId = 0;

/** A rule with its switch and, while switched on, its projected thresholds. */
@Component({
  selector: 'ph-rule-card',
  imports: [ReactiveFormsModule, ToggleSwitchModule],
  host: {
    class: 'ph-rule',
    role: 'group',
    '[class.is-enabled]': 'enabled().value',
    '[attr.aria-labelledby]': 'titleId',
  },
  template: `
    <div class="ph-rule-head">
      <div class="ph-rule-text">
        <h4 class="ph-rule-title" [id]="titleId">{{ title() }}</h4>
        <p class="ph-rule-description">{{ description() }}</p>
      </div>
      <p-toggleswitch [formControl]="enabled()" [ariaLabelledBy]="titleId" />
    </div>
    @if (enabled().value) {
      <div class="ph-rule-body"><ng-content /></div>
    }
  `,
  styleUrl: './rule-card.component.scss',
})
export class PhRuleCardComponent {
  readonly title = input.required<string>();
  readonly description = input.required<string>();
  readonly enabled = input.required<FormControl<boolean>>();

  protected readonly titleId = `ph-rule-${nextId++}`;
}
