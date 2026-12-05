import { routes } from './app.routes';

describe('routes', () => {
  const shell = routes.find((route) => route.path === '' && route.children);

  it('expõe alertas, detalhe e avaliação sem guarda de autenticação', () => {
    expect(shell?.canActivate).toBeUndefined();
    for (const path of ['alertas', 'alertas/:id', 'avaliacao', 'avaliacao/:campanha/:caso']) {
      expect(shell?.children?.find((route) => route.path === path)).toBeDefined();
    }
  });

  it('protege a saída do julgamento com gravação pendente', () => {
    const judgment = shell?.children?.find((route) => route.path === 'avaliacao/:campanha/:caso');
    expect(judgment?.canDeactivate).toHaveLength(1);
  });

  it('redireciona a raiz e rotas desconhecidas para alertas', () => {
    const root = shell?.children?.find((route) => route.path === '');
    expect(root?.redirectTo).toBe('alertas');
    expect(root?.pathMatch).toBe('full');
    expect(routes.find((route) => route.path === '**')?.redirectTo).toBe('alertas');
  });

  it('não mantém login, aprovações, auditoria ou administração', () => {
    const paths = [...routes, ...(shell?.children ?? [])].map((route) => route.path);
    for (const removed of ['login', 'approvals', 'audit', 'admin']) {
      expect(paths).not.toContain(removed);
    }
  });
});
