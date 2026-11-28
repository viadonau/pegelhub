export function downloadYaml(yaml: string, name: string): void {
  const url = URL.createObjectURL(new Blob([yaml], { type: 'application/yaml' }));
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = `${name}.yaml`;

  anchor.click();
  URL.revokeObjectURL(url);
}
