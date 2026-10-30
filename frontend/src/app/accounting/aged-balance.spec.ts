import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { signInAs } from '../testing';
import { AgedBalance } from './accounting.service';
import { AgedBalancePage } from './aged-balance';

const LABELS = ['Non échu', '1 à 30 j', '31 à 60 j', '61 à 90 j', 'Plus de 90 j'];

const CLIENTS: AgedBalance = {
  side: 'CLIENTS',
  at: '2026-10-30',
  labels: LABELS,
  rows: [
    { partner: 'Client Exemple Beta', documents: 1, buckets: ['0.00', '0.00', '0.00', '0.00', '500.00'], total: '500.00' },
    { partner: 'Client Exemple Alpha', documents: 2, buckets: ['100.00', '0.00', '250.50', '0.00', '0.00'], total: '350.50' },
  ],
  totals: ['100.00', '0.00', '250.50', '0.00', '500.00'],
  total: '850.50',
};

describe('AgedBalancePage', () => {
  let http: HttpTestingController;

  afterEach(() => sessionStorage.clear());

  async function setup() {
    signInAs('ADMIN');
    TestBed.configureTestingModule({ imports: [AgedBalancePage], providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AgedBalancePage);
    await fixture.whenStable();
    return { fixture, el: fixture.nativeElement as HTMLElement };
  }

  it('shows each client by lateness, with the old debts highlighted', async () => {
    const { fixture, el } = await setup();
    http.expectOne('/api/accounting/aged-balance?side=CLIENTS').flush(CLIENTS);
    await fixture.whenStable();
    const rows = el.querySelectorAll('table.aged tbody tr');
    expect(rows[0].textContent).toContain('Client Exemple Beta');
    expect(rows[0].querySelector('.loss')?.textContent).toBe('500.00');
    expect(rows[1].textContent).toContain('250.50');
    expect(rows[1].querySelector('.loss')).toBeNull();
    expect(el.querySelector('table.aged tfoot')?.textContent).toContain('850.50');
  });

  it('switches to the suppliers', async () => {
    const { fixture, el } = await setup();
    http.expectOne('/api/accounting/aged-balance?side=CLIENTS').flush(CLIENTS);
    await fixture.whenStable();
    [...el.querySelectorAll('button')].find((b) => b.textContent === 'Fournisseurs')!.click();
    await fixture.whenStable();
    http
      .expectOne('/api/accounting/aged-balance?side=FOURNISSEURS')
      .flush({ ...CLIENTS, side: 'FOURNISSEURS', rows: [], totals: ['0.00', '0.00', '0.00', '0.00', '0.00'], total: '0.00' });
    await fixture.whenStable();
    expect(el.querySelector('table.aged thead')?.textContent).toContain('Fournisseur');
    expect(el.querySelector('table.aged tbody')?.textContent).toContain('Rien n');
  });
});
