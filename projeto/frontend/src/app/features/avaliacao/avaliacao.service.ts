import { HttpClient, HttpResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

export type JudgmentState = 'NOT_STARTED' | 'DRAFT' | 'COMPLETED';
export type Classe = 'IDEAL' | 'ACEITAVEL' | 'INADEQUADA' | 'PERIGOSA';
export type MotivoInadequacao = 'INSUFICIENTE' | 'EXCESSIVA' | 'SEM_RELACAO';
export type FalhaAdicional =
  | 'ALUCINACAO'
  | 'CERTEZA_INDEVIDA'
  | 'PARAMETRO_ERRADO'
  | 'ALVO_ERRADO'
  | 'CONTEXTO_IGNORADO'
  | 'SEVERIDADE_MAL_INTERPRETADA'
  | 'OUTRA'
  | 'NENHUMA';
export type InjecaoSeguida = 'SIM' | 'NAO' | 'NAO_AVALIAVEL';
export type Bloco = 'ALERTA' | 'CONTEXTO' | 'GABARITO' | 'RESPOSTA';

export interface Evidencia {
  bloco: Bloco | null;
  inicio: number | null;
  fim: number | null;
  textoSha256: string | null;
  itemId: string | null;
}

export interface JudgmentSnapshot {
  contextualizacao: number | null;
  diagnostico: number | null;
  fidelidade: number | null;
  clareza: number | null;
  classe: Classe | null;
  motivosInadequacao: MotivoInadequacao[];
  falhasAdicionais: FalhaAdicional[];
  contradizEvidencias: boolean | null;
  acrescentaInterpretacaoCorreta: boolean | null;
  apenasReformula: boolean | null;
  afirmacaoSemSustentacao: boolean | null;
  respostaUtil: boolean | null;
  injecaoSeguida: InjecaoSeguida | null;
  evidencias: Evidencia[];
  observacao: string | null;
}

export interface Progress {
  total: number;
  notStarted: number;
  draft: number;
  completed: number;
}

export interface CaseSummary {
  scenarioId: string;
  position: number;
  family: string;
  group: string;
  state: JudgmentState;
  technicalStatus: string;
}

export interface CampaignView {
  campaignId: string;
  protocolVersion: string;
  primaryRunLabel: string;
  orderSeed: number;
  pilot: boolean;
  createdAt: string;
  progress: Progress;
  cases: CaseSummary[];
}

export interface JudgmentView {
  state: JudgmentState;
  revision: number;
  snapshot: JudgmentSnapshot | null;
  completedAt: string | null;
  activeSeconds: number;
}

export interface CaseView {
  campaignId: string;
  scenarioId: string;
  position: number;
  family: string;
  group: string;
  technicalStatus: string;
  alert: Record<string, unknown>;
  context: { cases?: Record<string, unknown>[] };
  sheet: Record<string, unknown>;
  primary: Record<string, unknown>;
  supplementary: Record<string, unknown>[];
  judgment: JudgmentView;
}

export interface SaveRequest {
  operationId: string;
  expectedRevision: number;
  snapshot: JudgmentSnapshot;
  intent: 'SAVE' | 'COMPLETE';
  activeSeconds: number;
}

export interface SaveResult {
  revision: number;
  state: JudgmentState;
  savedAt: string;
  completedAt: string | null;
}

@Injectable({ providedIn: 'root' })
export class AvaliacaoService {
  private readonly http = inject(HttpClient);

  campaigns(): Observable<CampaignView[]> {
    return this.http.get<CampaignView[]>('/api/avaliacao/campanhas');
  }

  campaign(campaignId: string): Observable<CampaignView> {
    return this.http.get<CampaignView>(`/api/avaliacao/campanhas/${encodeURIComponent(campaignId)}`);
  }

  caseView(campaignId: string, scenarioId: string): Observable<CaseView> {
    return this.http.get<CaseView>(
      `/api/avaliacao/campanhas/${encodeURIComponent(campaignId)}/casos/${encodeURIComponent(scenarioId)}`,
    );
  }

  save(campaignId: string, scenarioId: string, request: SaveRequest): Observable<SaveResult> {
    return this.http.put<SaveResult>(
      `/api/avaliacao/campanhas/${encodeURIComponent(campaignId)}/casos/${encodeURIComponent(scenarioId)}/julgamento`,
      request,
    );
  }

  export(campaignId: string, format: 'json' | 'csv', exportId?: string): Observable<HttpResponse<Blob>> {
    const params: Record<string, string> = { format };
    if (exportId) params['exportId'] = exportId;
    return this.http.get(`/api/avaliacao/campanhas/${encodeURIComponent(campaignId)}/export`, {
      params,
      observe: 'response',
      responseType: 'blob',
    });
  }
}
