import { AlertOrigin, RecommendationState } from './alert.service';

const RECOMMENDATION_STATES = new Set<RecommendationState>([
  'GERANDO',
  'AGUARDANDO',
  'INFORMATIVO',
  'ERRO_GERACAO',
]);
const ALERT_ORIGINS = new Set<AlertOrigin>(['WAZUH', 'CORPUS']);

export function parsePage(value: string | null): number {
  return parseInteger(value, 0, Number.MAX_SAFE_INTEGER) ?? 0;
}

export function parsePageSize(value: string | null): number {
  return parseInteger(value, 1, 100) ?? 25;
}

export function parseRecommendationState(value: string | null): RecommendationState | undefined {
  return value !== null && RECOMMENDATION_STATES.has(value as RecommendationState)
    ? (value as RecommendationState)
    : undefined;
}

export function parseAlertOrigin(value: string | null): AlertOrigin | undefined {
  return value !== null && ALERT_ORIGINS.has(value as AlertOrigin)
    ? (value as AlertOrigin)
    : undefined;
}

function parseInteger(value: string | null, minimum: number, maximum: number): number | undefined {
  if (value === null || !/^\d+$/.test(value.trim())) return undefined;
  const parsed = Number(value);
  return Number.isSafeInteger(parsed) && parsed >= minimum && parsed <= maximum
    ? parsed
    : undefined;
}
