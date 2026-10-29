import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { signInAs } from '../testing';
import { Bank } from './bank';
import { BookLine, Reconciliation, StatementLine } from './bank.service';

const FRAIS: StatementLine = { id: 11, date: '2031-01-03', label: 'FRAIS', amount: '-5.00', matched: false };
const ESPECES: StatementLine = { id: 12, date: '2031-01-12', label: 'REMISE ESPECES', amount: '250.00', matched: false };
const VIREMENT: StatementLine = { id: 10, date: '2031-01-02', label: 'VIREMENT CLIENT', amount: '1200.00', matched: true };

const FREE: BookLine[] = [
  { id: 21, date: '2031-01-10', label: 'Règlement FAC-1', amount: '250.00' },
  { id: 22, date: '2031-01-11', label: 'Règlement FAC-2', amount: '250.00' },
  { id: 23, date: '2031-01-30', label: 'Remise chèque', amount: '500.00' },
];

const STATE: Reconciliation = {
  at: '2031-01-31',
  statementBalance: '1145.00',
  bookBalance: '1650.00',
  difference: '-505.00',
  unmatchedStatement: [FRAIS, ESPECES],
  unmatchedBook: FREE,
  reconciled: true,
};

describe('Bank', () => {
  let http: HttpTestingController;

  afterEach(() => {
    vi.useRealTimers();
    sessionStorage.clear();
  });

  // Chaque chargement demande trois choses : l'état, le relevé du mois, les écritures libres.
  function flushLoad(state = STATE) {
    const r = http.expectOne((req) => req.url === '/api/bank/reconciliation');
    expect(r.request.params.get('at')).toBe('2031-01-31');
    r.flush(state);
    const s = http.expectOne((req) => req.url === '/api/bank/statement' && req.method === 'GET');
    expect(s.request.params.get('from')).toBe('2031-01-01');
    s.flush([VIREMENT, FRAIS, ESPECES]);
    http.expectOne((req) => req.url === '/api/bank/book-lines').flush(FREE);
  }

  async function setup() {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date(2031, 0, 31));
    signInAs('ADMIN');
    TestBed.configureTestingModule({ imports: [Bank], providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Bank);
    const el = fixture.nativeElement as HTMLElement;
    flushLoad();
    await fixture.whenStable();
    const button = (text: string) => [...el.querySelectorAll('button')].find((b) => b.textContent?.trim() === text)!;
    return { fixture, el, button };
  }

  it('shows both balances, the gap and what explains it', async () => {
    const { el } = await setup();
    expect(el.querySelector('table.balances')?.textContent).toMatch(/1145\.00.*1650\.00.*-505\.00/s);
    expect(el.querySelector('.ok')?.textContent).toContain('Écart entièrement expliqué');
    expect(el.querySelector('table.unmatched-statement')?.textContent).toContain('FRAIS');
    expect(el.querySelector('table.unmatched-book')?.textContent).toContain('Remise chèque');
    expect(el.querySelector('table.statement')?.textContent).toMatch(/VIREMENT CLIENT.*Oui/);
  });

  it('offers only the book lines of the same amount, then matches', async () => {
    const { fixture, el } = await setup();
    const rows = el.querySelectorAll('table.unmatched-statement tbody tr');
    rows[1].querySelector('button')!.click(); // REMISE ESPECES, 250.00
    await fixture.whenStable();
    const choices = [...el.querySelectorAll('.picker button.candidate')].map((b) => b.textContent ?? '');
    expect(choices).toHaveLength(2); // les deux 250, pas le chèque de 500
    expect(choices[0]).toContain('Règlement FAC-1');

    (el.querySelectorAll('.picker button.candidate')[0] as HTMLButtonElement).click();
    const req = http.expectOne({ method: 'POST', url: '/api/bank/statement/12/match' });
    expect(req.request.body).toEqual({ journalLineId: 21 });
    req.flush({ ...ESPECES, matched: true });
    flushLoad();
    await fixture.whenStable();
    expect(el.querySelector('[role="status"]')?.textContent).toContain('Opération pointée.');
    expect(el.querySelector('.picker')).toBeNull();
  });

  it('books a bank-only operation on the account that fits its direction', async () => {
    const { fixture, el, button } = await setup();
    el.querySelectorAll('table.unmatched-statement tbody tr')[0].querySelector('button')!.click(); // FRAIS, -5.00
    await fixture.whenStable();
    expect(el.querySelector('.picker')?.textContent).toContain('opération à passer en comptabilité');
    expect(el.querySelector('.picker')?.textContent).toContain('Agios (6311)');
    expect(el.querySelector('.picker')?.textContent).not.toContain('Intérêts reçus');

    button('Frais bancaires (6147)').click();
    const req = http.expectOne({ method: 'POST', url: '/api/bank/statement/11/book' });
    expect(req.request.body).toEqual({ account: '6147' });
    req.flush({ ...FRAIS, matched: true });
    flushLoad();
    await fixture.whenStable();
    expect(el.querySelector('[role="status"]')?.textContent).toContain('Écriture passée en 6147 et pointée.');
  });

  it('offers interest received for money coming in', async () => {
    const { fixture, el } = await setup();
    el.querySelectorAll('table.unmatched-statement tbody tr')[1].querySelector('button')!.click(); // REMISE ESPECES, +250
    await fixture.whenStable();
    expect(el.querySelector('.picker')?.textContent).toContain('Intérêts reçus (7381)');
    expect(el.querySelector('.picker')?.textContent).not.toContain('Agios');
  });

  it('imports a file, auto-matches and unmatches', async () => {
    const { fixture, el, button } = await setup();
    const input = el.querySelector<HTMLInputElement>('input[type="file"]')!;
    Object.defineProperty(input, 'files', { value: [new File(['02/01/2031;X;1,00'], 'releve.csv')] });
    input.dispatchEvent(new Event('change'));
    await vi.waitFor(() => http.expectOne({ method: 'POST', url: '/api/bank/statement' }).flush({ imported: 3, skipped: 2 }));
    flushLoad();
    await fixture.whenStable();
    expect(el.querySelector('[role="status"]')?.textContent).toContain('3 opération(s) importée(s), 2 déjà présente(s).');

    button('Pointage automatique').click();
    const auto = http.expectOne({ method: 'POST', url: '/api/bank/auto-match?at=2031-01-31' });
    auto.flush({ matched: 0 });
    flushLoad();
    await fixture.whenStable();
    expect(el.querySelector('[role="status"]')?.textContent).toContain('Rien à pointer sans ambiguïté.');

    el.querySelector<HTMLButtonElement>('button[aria-label="Dépointer VIREMENT CLIENT"]')!.click();
    http.expectOne({ method: 'DELETE', url: '/api/bank/statement/10/match' }).flush({ ...VIREMENT, matched: false });
    flushLoad();
    await fixture.whenStable();
    expect(el.querySelector('[role="status"]')?.textContent).toContain('Opération dépointée.');
  });

  it('shows the line number of a bad statement', async () => {
    const { fixture, el } = await setup();
    const input = el.querySelector<HTMLInputElement>('input[type="file"]')!;
    Object.defineProperty(input, 'files', { value: [new File(['x'], 'releve.csv')] });
    input.dispatchEvent(new Event('change'));
    await vi.waitFor(() =>
      http
        .expectOne({ method: 'POST', url: '/api/bank/statement' })
        .flush({ message: 'Ligne 3 : montant « douze » illisible.' }, { status: 400, statusText: 'Bad Request' }),
    );
    await fixture.whenStable();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('Ligne 3');
  });
});
