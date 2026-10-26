import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { signInAs } from '../testing';
import { Accounting } from './accounting';
import { Entry, Ledger, TrialBalance } from './accounting.service';

const ACCOUNTS = [
  { code: '3421', name: 'Clients' },
  { code: '7111', name: 'Ventes de marchandises' },
];

const ENTRY: Entry = {
  id: 1,
  journal: 'VT',
  journalTitle: 'Ventes',
  date: '2026-10-25',
  label: 'Facture FAC-00006 – Client Exemple Gamma',
  lines: [
    { accountCode: '3421', accountName: 'Clients', debit: '3612.00', credit: '0.00' },
    { accountCode: '7111', accountName: 'Ventes de marchandises', debit: '0.00', credit: '3010.00' },
    { accountCode: '4455', accountName: 'État – TVA facturée', debit: '0.00', credit: '602.00' },
  ],
};

const BALANCE: TrialBalance = {
  rows: [
    { accountCode: '3421', accountName: 'Clients', debit: '3612.00', credit: '1000.00', debitBalance: '2612.00', creditBalance: '0.00' },
    { accountCode: '5141', accountName: 'Banques', debit: '1000.00', credit: '0.00', debitBalance: '1000.00', creditBalance: '0.00' },
    { accountCode: '7111', accountName: 'Ventes de marchandises', debit: '0.00', credit: '3612.00', debitBalance: '0.00', creditBalance: '3612.00' },
  ],
  totalDebit: '4612.00',
  totalCredit: '4612.00',
  totalDebitBalance: '3612.00',
  totalCreditBalance: '3612.00',
};

const LEDGER: Ledger = {
  accountCode: '7111',
  accountName: 'Ventes de marchandises',
  opening: '0.00',
  lines: [{ date: '2026-10-25', journal: 'VT', label: 'Facture FAC-00006', debit: '0.00', credit: '3010.00', balance: '-3010.00' }],
  totalDebit: '0.00',
  totalCredit: '3010.00',
  closing: '-3010.00',
};

describe('Accounting', () => {
  let http: HttpTestingController;

  afterEach(() => {
    vi.useRealTimers();
    sessionStorage.clear();
  });

  async function setup() {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date(2026, 9, 26)); // 26 octobre 2026
    signInAs('ADMIN');
    TestBed.configureTestingModule({ imports: [Accounting], providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Accounting);
    const el = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
    http.expectOne('/api/accounting/accounts').flush(ACCOUNTS);
    const journal = http.expectOne((r) => r.url === '/api/accounting/journal');
    expect(journal.request.params.get('from')).toBe('2026-10-01'); // mois en cours par défaut
    expect(journal.request.params.get('to')).toBe('2026-10-31');
    expect(journal.request.params.has('journal')).toBe(false); // « Tous »
    journal.flush([ENTRY]);
    await fixture.whenStable();
    return { fixture, el };
  }

  const tab = (el: HTMLElement, name: string) => [...el.querySelectorAll<HTMLButtonElement>('.tabs button')].find((b) => b.textContent === name)!;

  it('shows each entry with debits and credits, credits shifted right', async () => {
    const { el } = await setup();
    const rows = el.querySelectorAll('table.entry tbody tr');
    expect(el.querySelector('caption')?.textContent).toContain('FAC-00006');
    expect(rows[0].textContent).toContain('3612.00');
    expect(rows[1].querySelector('.credit-side')?.textContent).toContain('7111');
  });

  it('shows a balanced trial balance and opens the ledger of a clicked account', async () => {
    const { fixture, el } = await setup();
    tab(el, 'Balance').click();
    await fixture.whenStable();
    http.expectOne((r) => r.url === '/api/accounting/trial-balance').flush(BALANCE);
    await fixture.whenStable();
    expect(el.querySelector('table.balance tfoot')?.textContent).toContain('4612.00');
    expect(el.querySelector('.ok')?.textContent).toContain('Balance équilibrée');

    el.querySelector<HTMLButtonElement>('button[aria-label="Grand livre du compte 7111"]')!.click();
    await fixture.whenStable();
    const req = http.expectOne((r) => r.url === '/api/accounting/ledger');
    expect(req.request.params.get('account')).toBe('7111');
    req.flush(LEDGER);
    await fixture.whenStable();
    expect(tab(el, 'Grand livre').getAttribute('aria-pressed')).toBe('true');
    expect(el.querySelector('table.ledger tfoot')?.textContent).toContain('3010.00 C'); // solde créditeur
  });

  it('catches up the missing entries then reloads', async () => {
    const { fixture, el } = await setup();
    [...el.querySelectorAll('button')].find((b) => b.textContent?.includes('Rattraper'))!.click();
    http.expectOne({ method: 'POST', url: '/api/accounting/catch-up' }).flush({ documents: 12 });
    await fixture.whenStable();
    http.expectOne((r) => r.url === '/api/accounting/journal').flush([ENTRY]);
    await fixture.whenStable();
    expect(el.querySelector('[role="status"]')?.textContent).toContain('12 écriture(s) créée(s).');
  });
});
