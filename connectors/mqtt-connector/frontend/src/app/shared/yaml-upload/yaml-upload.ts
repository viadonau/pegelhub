import { Component, input, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';

@Component({
  selector: 'app-yaml-upload',
  imports: [MatButtonModule, MatIconModule],
  templateUrl: './yaml-upload.html',
  styleUrl: './yaml-upload.scss',
})
export class YamlUploadComponent {
  readonly fileSelected = output<File>();
  readonly disabled = input(false);

  protected selectedFile = signal<File | null>(null);
  protected preview = signal<string | null>(null);
  protected error = signal<string | null>(null);

  protected onFileChange(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    if (!file || this.disabled()) return;
    if (file.size > 1_048_576) {
      this.error.set('Die Datei darf maximal 1 MB groß sein.');
      this.selectedFile.set(null);
      this.preview.set(null);
      return;
    }

    if (!file.name.endsWith('.yml') && !file.name.endsWith('.yaml')) {
      this.error.set('Nur .yml- oder .yaml-Dateien sind erlaubt.');
      this.selectedFile.set(null);
      this.preview.set(null);
      return;
    }

    this.error.set(null);
    this.selectedFile.set(file);

    const reader = new FileReader();
    reader.onload = () => {
      if (this.selectedFile() === file) this.preview.set(reader.result as string);
    };
    reader.readAsText(file);
  }

  protected confirm(): void {
    const file = this.selectedFile();
    if (file && !this.disabled()) this.fileSelected.emit(file);
  }

  protected reset(): void {
    this.selectedFile.set(null);
    this.preview.set(null);
    this.error.set(null);
  }
}
