import { alertLevelLabel, alertLevelTone } from './alert-level';

describe('alert level presentation', () => {
  it.each([
    [4, 'low'],
    [5, 'medium'],
    [9, 'medium'],
    [10, 'high'],
    [13, 'high'],
    [14, 'critical'],
  ] as const)('classifica o nível %i como %s', (level, expected) => {
    expect(alertLevelTone(level)).toBe(expected);
  });

  it('descreve nível e intensidade em português para tecnologias assistivas', () => {
    expect(alertLevelLabel(10)).toBe('Nível 10, intensidade alta');
  });
});
