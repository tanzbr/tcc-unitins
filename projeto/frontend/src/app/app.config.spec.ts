import { LOCALE_ID } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { appConfig } from './app.config';

describe('appConfig', () => {
  it('configura o locale público como português do Brasil', () => {
    TestBed.configureTestingModule({ providers: appConfig.providers });

    expect(TestBed.inject(LOCALE_ID)).toBe('pt-BR');
  });
});
