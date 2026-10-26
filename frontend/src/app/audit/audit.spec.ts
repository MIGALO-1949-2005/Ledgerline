import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { signInAs } from '../testing';
import { Audit } from './audit';

describe('Audit', () => {
  afterEach(() => sessionStorage.clear());

  it('shows who did what, and whether the server accepted it', async () => {
    signInAs('ADMIN');
    TestBed.configureTestingModule({ imports: [Audit], providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Audit);
    await fixture.whenStable();
    http.expectOne((r) => r.url === '/api/audit').flush({ page: 0, size: 50, totalElements: 2, totalPages: 1, content: [
      { id: 2, at: '2026-10-25T21:00:32Z', actor: 'admin@ledgerline.example', method: 'POST', path: '/api/partners', status: 201 },
      { id: 1, at: '2026-10-25T20:59:00Z', actor: 'inconnu@exemple.test', method: 'POST', path: '/api/auth/login', status: 401 },
    ] });
    await fixture.whenStable();

    const rows = (fixture.nativeElement as HTMLElement).querySelectorAll('tbody tr');
    expect(rows[0].textContent).toContain('POST /api/partners');
    expect(rows[0].textContent).toContain('OK (201)');
    expect(rows[1].textContent).toContain('inconnu@exemple.test');
    expect(rows[1].querySelector('.warn')?.textContent).toContain('Refusé (401)');
  });

  it('filters by person after the typing stops', async () => {
    signInAs('ADMIN');
    TestBed.configureTestingModule({ imports: [Audit], providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Audit);
    await fixture.whenStable();
    http.expectOne((r) => r.url === '/api/audit').flush({ page: 0, size: 50, totalElements: 0, totalPages: 0, content: [] });

    const input = (fixture.nativeElement as HTMLElement).querySelector<HTMLInputElement>('input[type="search"]')!;
    input.value = 'commercial';
    input.dispatchEvent(new Event('input'));
    await new Promise((resolve) => setTimeout(resolve, 350));
    await fixture.whenStable();
    const req = http.expectOne((r) => r.url === '/api/audit');
    expect(req.request.params.get('actor')).toBe('commercial');
    expect(req.request.params.get('page')).toBe('0');
  });
});
