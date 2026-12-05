export type AlertLevelTone = 'low' | 'medium' | 'high' | 'critical';

export function alertLevelTone(level: number): AlertLevelTone {
  if (level <= 4) return 'low';
  if (level <= 9) return 'medium';
  if (level <= 13) return 'high';
  return 'critical';
}

export function alertLevelLabel(level: number): string {
  const labels: Record<AlertLevelTone, string> = {
    low: 'baixa',
    medium: 'média',
    high: 'alta',
    critical: 'crítica',
  };
  return `Nível ${level}, intensidade ${labels[alertLevelTone(level)]}`;
}
