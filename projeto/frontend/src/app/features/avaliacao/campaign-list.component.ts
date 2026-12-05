import { DatePipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { HttpResponse } from '@angular/common/http';

import { AvaliacaoService, CampaignView, JudgmentState } from './avaliacao.service';

@Component({
  selector: 'app-campaign-list',
  imports: [DatePipe, RouterLink, MatButtonModule, MatIconModule, MatProgressBarModule],
  templateUrl: './campaign-list.component.html',
  styleUrl: './campaign-list.component.scss',
})
export class CampaignListComponent implements OnInit {
  private readonly service = inject(AvaliacaoService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  readonly campaigns = signal<CampaignView[]>([]);
  readonly selectedId = signal<string | null>(null);
  readonly loading = signal(false);
  readonly loadError = signal('');
  readonly exportMessage = signal('');
  readonly lastExportId = signal<string | null>(null);
  readonly campaign = computed(
    () => this.campaigns().find((item) => item.campaignId === this.selectedId()) ?? this.campaigns()[0] ?? null,
  );
  readonly nextCase = computed(
    () => this.campaign()?.cases.find((item) => item.state !== 'COMPLETED')?.scenarioId ?? null,
  );

  ngOnInit(): void {
    this.selectedId.set(this.route.snapshot.queryParamMap.get('campanha'));
    this.reload();
  }

  reload(): void {
    this.loading.set(true);
    this.loadError.set('');
    this.service.campaigns().subscribe({
      next: (campaigns) => {
        this.campaigns.set(campaigns);
        this.loading.set(false);
      },
      error: () => {
        this.loadError.set('Não foi possível carregar as campanhas.');
        this.loading.set(false);
      },
    });
  }

  select(campaignId: string): void {
    this.selectedId.set(campaignId);
    this.lastExportId.set(null);
    void this.router.navigate([], { relativeTo: this.route, queryParams: { campanha: campaignId } });
  }

  continueEvaluation(): void {
    const campaign = this.campaign();
    const next = this.nextCase();
    if (!campaign || !next) return;
    void this.router.navigate(['/avaliacao', campaign.campaignId, next]);
  }

  exportData(format: 'json' | 'csv'): void {
    const campaign = this.campaign();
    if (!campaign) return;
    this.exportMessage.set('');
    const exportId = format === 'csv' ? (this.lastExportId() ?? undefined) : undefined;
    this.service.export(campaign.campaignId, format, exportId).subscribe({
      next: (response) => this.download(response, campaign.campaignId, format),
      error: () => this.exportMessage.set('Não foi possível exportar os dados.'),
    });
  }

  stateLabel(state: JudgmentState | null): string {
    switch (state) {
      case 'COMPLETED':
        return 'Concluído';
      case 'DRAFT':
        return 'Em andamento';
      case 'NOT_STARTED':
        return 'Não iniciado';
      default:
        return '—';
    }
  }

  private download(response: HttpResponse<Blob>, campaignId: string, format: 'json' | 'csv'): void {
    const exportId = response.headers.get('X-Export-Id');
    if (format === 'json' && exportId) this.lastExportId.set(exportId);
    if (!response.body) return;
    const url = URL.createObjectURL(response.body);
    const anchor = document.createElement('a');
    anchor.href = url;
    anchor.download = `${campaignId}-${(exportId ?? 'export').slice(0, 12)}.${format}`;
    anchor.click();
    URL.revokeObjectURL(url);
    this.exportMessage.set(
      format === 'json'
        ? 'JSON exportado. O CSV seguinte usará o mesmo snapshot.'
        : 'CSV exportado.',
    );
  }
}
