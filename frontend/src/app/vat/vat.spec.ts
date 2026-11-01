import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ConfirmService } from '../confirm/confirm.service';
import { signInAs } from '../testing';
import { Vat } from './vat';
import { Declaration, VatReport, periodOf } from './vat.service';

const REPORT: VatReport = {
  from: '2026-10-01',
  to: '2026-10-31',
  collected: [{ rate: '20', base: '1289.58', vat: '257.92' }],
  totalCollected: '257.92',
  deductible: [{ rate: '20', base: '3570.00', vat: '714.00' }],
  totalDeductible: '714.00',
  toPay: '0.00',
  credit: '456.08',
};

describe('periodOf', () => {
  it('turns a month or a quarter into two dates', () => {
    expect(periodOf('MONTH', 2026, 10)).toEqual({ from: '2026-10-01', to: '2026-10-31' });
    expect(periodOf('MONTH', 2028, 2)).toEqual({ from: '2028-02-01', to: '2028-02-29' }); // année bissextile
    expect(periodOf('MONTH', 2026, 2)).toEqual({ from: '2026-02-01', to: '2026-02-28' });
    expect(periodOf('QUARTER', 2026, 4)).toEqual({ from: '2026-10-01', to: '2026-12-31' });
    expect(periodOf('QUARTER', 2026, 1)).toEqual({ from: '2026-01-01', to: '2026-03-31' });
  });
});

describe('Vat', () => {
  let http: HttpTestingController;

  afterEach(() => {
    vi.useRealTimers();
    sessionStorage.clear();
  });

  async function setup() {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date(2026, 9, 26)); // 26 octobre 2026
    signInAs('ADMIN');
    TestBed.configureTestingModule({ imports: [Vat], providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Vat);
    await fixture.whenStable();
    return { fixture, el: fixture.nativeElement as HTMLElement };
  }

  it('shows the current month by rate and the VAT credit', async () => {
    const { fixture, el } = await setup();
    const req = http.expectOne((r) => r.url === '/api/vat');
    expect(req.request.params.get('from')).toBe('2026-10-01');
    expect(req.request.params.get('to')).toBe('2026-10-31');
    req.flush(REPORT);
    await fixture.whenStable();

    expect(el.querySelector('table.collected tbody')?.textContent).toContain('20 %');
    expect(el.querySelector('table.collected tfoot')?.textContent).toContain('257.92');
    expect(el.querySelector('table.deductible tfoot')?.textContent).toContain('714.00');
    expect(el.querySelector('[role="status"]')?.textContent).toContain('Crédit de TVA : 456.08 DH');
  });

  it('switches to a quarter and asks the server again', async () => {
    const { fixture, el } = await setup();
    http.expectOne((r) => r.url === '/api/vat').flush(REPORT);
    await fixture.whenStable();

    const kind = el.querySelector<HTMLSelectElement>('select[formControlName="kind"]')!;
    kind.value = 'QUARTER';
    kind.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    const req = http.expectOne((r) => r.url === '/api/vat');
    expect([req.request.params.get('from'), req.request.params.get('to')]).toEqual(['2026-10-01', '2026-12-31']);
    req.flush({ ...REPORT, collected: [], totalCollected: '0.00', deductible: [], totalDeductible: '0.00', toPay: '0.00', credit: '0.00' });
    await fixture.whenStable();

    expect(el.querySelector('table.collected tbody')?.textContent).toContain('Aucun encaissement');
    expect(el.querySelector('[role="status"]')?.textContent).toContain('TVA à payer : 0.00 DH');
  });

  it('declares the chosen period after confirmation, then pays it', async () => {
    const { fixture, el } = await setup();
    http.expectOne((r) => r.url === '/api/vat').flush(REPORT);
    http.expectOne('/api/vat/declarations').flush([]);
    await fixture.whenStable();
    const ask = vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValue(true);
    [...el.querySelectorAll('button')].find((b) => b.textContent?.includes('Déclarer cette période'))!.click();
    await fixture.whenStable();
    expect(ask.mock.calls[0][0].message).toContain('Du 01/10/2026 au 31/10/2026.');
    http.expectOne({ method: 'POST', url: '/api/vat/declarations?from=2026-10-01&to=2026-10-31' }).flush(DECLARED);
    http.expectOne('/api/vat/declarations').flush([DECLARED]);
    await fixture.whenStable();
    expect([...el.querySelectorAll('[role="status"]')].map((s) => s.textContent).join()).toContain('Déclarée : 120.00 DH à payer.');
    expect(el.textContent).toContain('Cette période est déjà déclarée.');

    [...el.querySelectorAll('table.declarations button')][0].dispatchEvent(new Event('click'));
    http.expectOne({ method: 'POST', url: '/api/vat/declarations/3/pay?date=2026-10-26' }).flush({ ...DECLARED, paidOn: '2026-10-26' });
    http.expectOne('/api/vat/declarations').flush([{ ...DECLARED, paidOn: '2026-10-26' }]);
    await fixture.whenStable();
    expect(el.querySelector('table.declarations tbody')?.textContent).toContain('Payée le 26/10/2026');
  });

  it('flags an unpaid declaration after its deadline', async () => {
    const { fixture, el } = await setup();
    http.expectOne((r) => r.url === '/api/vat').flush(REPORT);
    http.expectOne('/api/vat/declarations').flush([{ ...DECLARED, from: '2026-08-01', to: '2026-08-31', dueOn: '2026-09-30' }]);
    await fixture.whenStable();
    expect(el.querySelector('table.declarations tbody')?.textContent).toContain('en retard');
  });
});

const DECLARED: Declaration = {
  id: 3,
  from: '2026-10-01',
  to: '2026-10-31',
  collected: '257.92',
  deductible: '137.92',
  creditUsed: '0.00',
  toPay: '120.00',
  newCredit: '0.00',
  dueOn: '2026-11-30',
  paidOn: null,
};
