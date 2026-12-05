import { DatePipe } from '@angular/common';
import { Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Subject, catchError, combineLatest, map, of, startWith, switchMap, tap } from 'rxjs';

import { alertLevelLabel, alertLevelTone } from '../../core/workspace/alert-level';
import { parseAlertOrigin, parsePage, parsePageSize, parseRecommendationState } from './alert-query';
import { AlertOrigin, AlertPage, AlertQuery, AlertService, RecommendationState } from './alert.service';

@Component({
  selector: 'app-alert-list',
  imports: [
    DatePipe,
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatPaginatorModule,
    MatProgressBarModule,
    MatSelectModule,
  ],
  templateUrl: './alert-list.component.html',
  styleUrl: './alert-list.component.scss',
})
export class AlertListComponent implements OnInit {
  private readonly destroyRef = inject(DestroyRef);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly alerts = inject(AlertService);
  private readonly refresh = new Subject<void>();

  readonly filters = new FormGroup({
    estado: new FormControl<RecommendationState | ''>('', { nonNullable: true }),
    origem: new FormControl<AlertOrigin | ''>('', { nonNullable: true }),
  });
  readonly result = signal<AlertPage | null>(null);
  readonly loadError = signal('');
  readonly loading = signal(false);
  readonly alertLevelLabel = alertLevelLabel;
  readonly alertLevelTone = alertLevelTone;
  private query: AlertQuery = { page: 0, size: 25 };

  ngOnInit(): void {
    combineLatest([this.route.queryParamMap, this.refresh.pipe(startWith(undefined))])
      .pipe(
        map(([params]) => ({
          estado: parseRecommendationState(params.get('estado')),
          origem: parseAlertOrigin(params.get('origem')),
          page: parsePage(params.get('page')),
          size: parsePageSize(params.get('size')),
        })),
        tap((query) => {
          this.query = query;
          this.filters.setValue(
            { estado: query.estado ?? '', origem: query.origem ?? '' },
            { emitEvent: false },
          );
          this.loading.set(true);
          this.loadError.set('');
        }),
        switchMap((query) =>
          this.alerts.list(query).pipe(
            map((result) => ({ result, error: '' })),
            catchError(() => of({ result: null, error: 'Não foi possível carregar os alertas.' })),
          ),
        ),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe(({ result, error }) => {
        if (result !== null) this.result.set(result);
        this.loadError.set(error);
        this.loading.set(false);
      });
  }

  applyFilters(): void {
    const value = this.filters.getRawValue();
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: {
        estado: value.estado || null,
        origem: value.origem || null,
        page: 0,
        size: this.query.size,
      },
    });
  }

  clearFilters(): void {
    this.filters.reset({ estado: '', origem: '' });
    this.applyFilters();
  }

  changePage(event: PageEvent): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { page: event.pageIndex, size: event.pageSize },
      queryParamsHandling: 'merge',
    });
  }

  reload(): void {
    this.refresh.next();
  }

  originLabel(origin: AlertOrigin): string {
    return origin === 'CORPUS' ? 'Corpus' : 'Wazuh';
  }
}
