import { parseAlertOrigin, parsePage, parsePageSize, parseRecommendationState } from './alert-query';

describe('alert-query', () => {
  it('aceita apenas estados e origens conhecidos', () => {
    expect(parseRecommendationState('ERRO_GERACAO')).toBe('ERRO_GERACAO');
    expect(parseRecommendationState('PROCESSADO')).toBeUndefined();
    expect(parseAlertOrigin('CORPUS')).toBe('CORPUS');
    expect(parseAlertOrigin('corpus')).toBeUndefined();
  });

  it('normaliza paginação inválida para os padrões', () => {
    expect(parsePage('-1')).toBe(0);
    expect(parsePage('3')).toBe(3);
    expect(parsePageSize('500')).toBe(25);
    expect(parsePageSize('50')).toBe(50);
  });
});
