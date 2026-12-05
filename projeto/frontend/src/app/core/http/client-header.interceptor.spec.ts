import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { clientHeaderInterceptor } from './client-header.interceptor';

describe('clientHeaderInterceptor', () => {
  let http: HttpClient;
  let controller: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([clientHeaderInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    controller = TestBed.inject(HttpTestingController);
  });

  afterEach(() => controller.verify());

  it('identifica as mutações da interface com X-TCC-Client: web', () => {
    http.post('/api/recomendacoes/1/decisao', {}).subscribe();

    const request = controller.expectOne('/api/recomendacoes/1/decisao');
    expect(request.request.headers.get('X-TCC-Client')).toBe('web');
    request.flush({});
  });

  it('não altera consultas', () => {
    http.get('/api/alertas').subscribe();

    const request = controller.expectOne('/api/alertas');
    expect(request.request.headers.has('X-TCC-Client')).toBe(false);
    request.flush({});
  });
});
