import { Routes } from '@angular/router';

export const routes: Routes = [
  {
    path: '',
    loadComponent: () =>
      import('./core/layout/app-shell.component').then((m) => m.AppShellComponent),
    children: [
      {
        path: 'alertas',
        loadComponent: () =>
          import('./features/alerts/alert-list.component').then((m) => m.AlertListComponent),
      },
      {
        path: 'alertas/:id',
        loadComponent: () =>
          import('./features/alerts/alert-detail.component').then((m) => m.AlertDetailComponent),
      },
      {
        path: 'avaliacao',
        loadComponent: () =>
          import('./features/avaliacao/campaign-list.component').then(
            (m) => m.CampaignListComponent,
          ),
      },
      {
        path: 'avaliacao/:campanha/:caso',
        canDeactivate: [(component: { canLeave: () => boolean | Promise<boolean> }) => component.canLeave()],
        loadComponent: () =>
          import('./features/avaliacao/judgment.component').then((m) => m.JudgmentComponent),
      },
      { path: '', pathMatch: 'full', redirectTo: 'alertas' },
    ],
  },
  { path: '**', redirectTo: 'alertas' },
];
