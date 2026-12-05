import { HttpInterceptorFn } from '@angular/common/http';

const MUTATIONS = new Set(['POST', 'PUT', 'PATCH', 'DELETE']);

/** O backend só aceita mutações com este cabeçalho e uma origem permitida (sem CORS aberto). */
export const clientHeaderInterceptor: HttpInterceptorFn = (request, next) =>
  next(
    MUTATIONS.has(request.method)
      ? request.clone({ setHeaders: { 'X-TCC-Client': 'web' } })
      : request,
  );
