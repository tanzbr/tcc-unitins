import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

export type AlertOrigin = 'WAZUH' | 'CORPUS';
export type RecommendationType = 'COM_ACAO' | 'COM_NOTIFICACAO' | 'INFORMATIVO';
export type RecommendationState = 'GERANDO' | 'AGUARDANDO' | 'INFORMATIVO' | 'ERRO_GERACAO';
export type DecisionOutcome = 'APROVADA' | 'REJEITADA';

export const LIVE_RUN = 'ao-vivo';

/** Estado da recomendação do alerta numa rodada; o alerta não tem estado próprio. */
export interface RunState {
  runLabel: string;
  state: RecommendationState;
}

export interface AlertSummary {
  id: string;
  externalId: string;
  origin: AlertOrigin;
  scenarioId: string | null;
  ruleId: string;
  level: number;
  description: string;
  agentId: string | null;
  occurredAt: string;
  receivedAt: string;
  runs: RunState[];
}

export interface AlertPage {
  items: AlertSummary[];
  total: number;
  page: number;
  size: number;
}

export interface AlertQuery {
  estado?: RecommendationState;
  origem?: AlertOrigin;
  page: number;
  size: number;
}

export interface RetrievedCase {
  alertId: string;
  score: number;
  factualSummary: string;
  previousAction: string | null;
  previousDecision: string | null;
  occurredAt: string;
}

export interface Decision {
  id: string;
  recomendacaoId: string;
  resultado: DecisionOutcome;
  justificativa: string | null;
  previaSimulada: Record<string, unknown> | null;
  operador: string;
  criadaEm: string;
}

export interface RecommendationView {
  id: string;
  runLabel: string;
  seed: number;
  state: RecommendationState;
  type: RecommendationType | null;
  classification: string | null;
  summary: string | null;
  rationale: string | null;
  actionSlug: string | null;
  parameters: Record<string, unknown> | null;
  historicalCaseIds: string[];
  retrievedContext: { cases?: RetrievedCase[] } | null;
  rawResponse: string | null;
  llmModel: string | null;
  promptVersion: string | null;
  promptSha256: string | null;
  modelOptions: Record<string, unknown> | null;
  errorCode: string | null;
  configFingerprint: string | null;
  createdAt: string;
  finishedAt: string | null;
  decision: Decision | null;
}

export interface AlertDetail extends Omit<AlertSummary, 'runs'> {
  payload: Record<string, unknown>;
  recommendations: RecommendationView[];
}

export interface DecisionRequest {
  resultado: DecisionOutcome;
  justificativa: string | null;
}

@Injectable({ providedIn: 'root' })
export class AlertService {
  private readonly http = inject(HttpClient);

  list(query: AlertQuery): Observable<AlertPage> {
    let params = new HttpParams().set('page', query.page).set('size', query.size);
    if (query.estado) params = params.set('estado', query.estado);
    if (query.origem) params = params.set('origem', query.origem);
    return this.http.get<AlertPage>('/api/alertas', { params });
  }

  detail(id: string): Observable<AlertDetail> {
    return this.http.get<AlertDetail>(`/api/alertas/${id}`);
  }

  decide(recommendationId: string, request: DecisionRequest): Observable<Decision> {
    return this.http.post<Decision>(`/api/recomendacoes/${recommendationId}/decisao`, request);
  }
}
