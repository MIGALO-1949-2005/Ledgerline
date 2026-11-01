import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ConfirmService } from '../confirm/confirm.service';
import { signInAs } from '../testing';
import { Accounting } from './accounting';
import { BalanceSheet, Entry, IncomeStatement, Ledger, TrialBalance } from './accounting.service';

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

const empty = (title: string) => ({ title, lines: [], total: '0.00' });

// Les chiffres de BALANCE, présentés en bilan : 2 612 de clients + 1 000 en banque = 3 612 de bénéfice.
const SHEET: BalanceSheet = {
  at: '2026-10-31',
  assets: [
    empty('Actif immobilisé (classe 2)'),
    { title: 'Actif circulant hors trésorerie (classe 3)', lines: [{ accountCode: '3421', accountName: 'Clients', amount: '2612.00' }], total: '2612.00' },
    { title: 'Trésorerie – actif (classe 5)', lines: [{ accountCode: '5141', accountName: 'Banques', amount: '1000.00' }], total: '1000.00' },
  ],
  totalAssets: '3612.00',
  liabilities: [
    {
      title: 'Financement permanent (classe 1)',
      lines: [{ accountCode: '1191', accountName: 'Résultat net (cumulé, sans clôture)', amount: '3612.00' }],
      total: '3612.00',
    },
    empty('Passif circulant hors trésorerie (classe 4)'),
    empty('Trésorerie – passif (classe 5)'),
  ],
  totalLiabilities: '3612.00',
};

const CPC: IncomeStatement = {
  from: '2026-10-01',
  to: '2026-10-31',
  sections: [
    { title: "Produits d'exploitation (71)", lines: [{ accountCode: '7111', accountName: 'Ventes de marchandises', amount: '3612.00' }], total: '3612.00' },
    empty("Charges d'exploitation (61)"),
    empty('Produits financiers (73)'),
    empty('Charges financières (63)'),
    empty('Produits non courants (75)'),
    empty('Charges non courantes (65)'),
    empty('Impôts sur les résultats (67)'),
  ],
  operatingResult: '3612.00',
  financialResult: '0.00',
  nonCurrentResult: '0.00',
  netResult: '3612.00',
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

  it('shows a balanced balance sheet at the « Au » date', async () => {
    const { fixture, el } = await setup();
    tab(el, 'Bilan').click();
    await fixture.whenStable();
    const req = http.expectOne((r) => r.url === '/api/accounting/balance-sheet');
    expect(req.request.params.get('at')).toBe('2026-10-31');
    req.flush(SHEET);
    await fixture.whenStable();
    const [assets, liabilities] = el.querySelectorAll('table.statement');
    expect(assets.textContent).toMatch(/Clients.*2612\.00/);
    expect(liabilities.textContent).toContain('Résultat net');
    expect(liabilities.querySelector('tfoot')?.textContent).toContain('3612.00');
    expect(el.querySelector('.ok')?.textContent).toContain('Bilan équilibré');
    expect(el.querySelector('[formControlName="from"]')).toBeNull(); // le bilan n'a qu'une date
  });

  it('shows the income statement results level by level', async () => {
    const { fixture, el } = await setup();
    tab(el, 'CPC').click();
    await fixture.whenStable();
    const req = http.expectOne((r) => r.url === '/api/accounting/income-statement');
    expect(req.request.params.get('from')).toBe('2026-10-01');
    req.flush(CPC);
    await fixture.whenStable();
    const results = [...el.querySelectorAll('table.statement tr.result')].map((r) => r.textContent);
    expect(results[0]).toMatch(/Résultat d’exploitation.*3612\.00/);
    expect(el.querySelector('table.statement tfoot')?.textContent).toMatch(/Résultat net.*3612\.00/);
  });

  it('closes the next year after confirmation, then lists it', async () => {
    const { fixture, el } = await setup();
    tab(el, 'Clôture').click();
    await fixture.whenStable();
    http.expectOne('/api/accounting/closings').flush({ closed: [], next: 2025 });
    await fixture.whenStable();
    expect(el.querySelector('form[aria-label="Période et filtres"]')).toBeNull(); // pas de dates ici
    expect(el.querySelector('table.closings')?.textContent).toContain('Aucun exercice clôturé');

    const ask = vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValueOnce(false).mockResolvedValueOnce(true);
    const closeButton = () => [...el.querySelectorAll('button')].find((b) => b.textContent?.includes("Clôturer l'exercice 2025"))!;
    closeButton().click();
    await fixture.whenStable();
    http.expectNone('/api/accounting/closings?year=2025'); // annulé : rien n'est envoyé
    closeButton().click();
    await fixture.whenStable();
    expect(ask).toHaveBeenCalledTimes(2);
    expect(ask.mock.calls[0][0].title).toBe("Clôturer l'exercice 2025 ?");
    http.expectOne({ method: 'POST', url: '/api/accounting/closings?year=2025' })
      .flush({ year: 2025, result: '4659.11', closedAt: '2026-01-05T10:00:00Z' });
    await fixture.whenStable();
    http.expectOne('/api/accounting/closings').flush({ closed: [{ year: 2025, result: '4659.11', closedAt: '2026-01-05T10:00:00Z' }], next: 2026 });
    await fixture.whenStable();
    expect(el.querySelector('[role="status"]')?.textContent).toContain('Exercice 2025 clôturé : résultat de 4659.11 reporté à nouveau.');
    expect(el.querySelector('table.closings tbody')?.textContent).toContain('2025');
  });

  it('shows why a closing is refused', async () => {
    const { fixture, el } = await setup();
    tab(el, 'Clôture').click();
    await fixture.whenStable();
    http.expectOne('/api/accounting/closings').flush({ closed: [], next: 2026 });
    await fixture.whenStable();
    vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValue(true);
    [...el.querySelectorAll('button')].find((b) => b.textContent?.includes("Clôturer l'exercice 2026"))!.click();
    await fixture.whenStable();
    http.expectOne({ method: 'POST', url: '/api/accounting/closings?year=2026' }).flush(
      { message: "L'exercice 2026 n'est pas terminé : on le clôture à partir du 1er janvier 2027." },
      { status: 409, statusText: 'Conflict' },
    );
    await fixture.whenStable();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain("n'est pas terminé");
  });

  it('exports the journal of the shown period for the accountant', async () => {
    const { el } = await setup();
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
    const url = vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:test');
    vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => {});
    [...el.querySelectorAll('button')].find((b) => b.textContent?.includes('Exporter le journal (CSV)'))!.click();
    const req = http.expectOne((r) => r.url === '/api/accounting/journal.csv');
    expect([req.request.params.get('from'), req.request.params.get('to')]).toEqual(['2026-10-01', '2026-10-31']);
    req.flush(new Blob(['Date;Journal']));
    expect(url).toHaveBeenCalled();
    expect(click).toHaveBeenCalled();
    vi.restoreAllMocks();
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
