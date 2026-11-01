import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { signInAs } from '../testing';
import { PayrollPage } from './payroll';
import { Employee, MonthSummary, Payslip, Variables } from './payroll.service';

const UN: Employee = {
  id: 1,
  name: 'Salarié Exemple Un',
  jobTitle: 'Magasinier',
  cnssNumber: null,
  hiredOn: '2020-01-15',
  baseSalary: '10000.00',
  dependents: 2,
  active: true,
};

const slip = (id: number, name: string, gross: string, ir: string, net: string, cost: string): Payslip => ({
  id,
  employeeId: id,
  period: '2026-09-01',
  employeeName: name,
  jobTitle: null,
  cnssNumber: null,
  dependents: 0,
  gross,
  cnss: '0.00',
  ipe: '0.00',
  amo: '0.00',
  professionalExpenses: '0.00',
  taxableIncome: '0.00',
  irBeforeFamily: ir,
  familyDeduction: '0.00',
  ir,
  net,
  employerCnss: '0.00',
  employerIpe: '0.00',
  employerAmo: '0.00',
  familyAllowance: '0.00',
  trainingTax: '0.00',
  employerCost: cost,
  paidOn: null,
  baseSalary: gross,
  absenceDays: '0',
  absenceDeduction: '0.00',
  overtimeHours: '0',
  overtimePay: '0.00',
  bonus: '0.00',
});

const VARS: Variables[] = [
  { employeeId: 1, employeeName: 'Salarié Exemple Un', baseSalary: '10000.00', absenceDays: '0', overtimeHours: '0', bonus: '0.00', locked: false },
];

const SUMMARY: MonthSummary = {
  period: '2026-09',
  payslips: 1,
  gross: '10000.00',
  net: '8979.00',
  netToPay: '8979.00',
  cnssDue: '2278.80',
  cnssDeadline: '2026-10-10',
  cnssPaidOn: null,
  irDue: '514.80',
  irDeadline: '2026-10-31',
  irPaidOn: null,
};
const EMPTY: MonthSummary = { ...SUMMARY, payslips: 0, gross: '0.00', net: '0.00', netToPay: '0.00', cnssDue: '0.00', irDue: '0.00' };

describe('PayrollPage', () => {
  let http: HttpTestingController;

  afterEach(() => {
    vi.useRealTimers();
    sessionStorage.clear();
  });

  // Chaque chargement du mois demande les bulletins puis le récapitulatif.
  function flushMonth(payslips: Payslip[], summary: MonthSummary, variables: Variables[] = VARS) {
    http.expectOne('/api/payroll?period=2026-09').flush(payslips);
    http.expectOne('/api/payroll/summary?period=2026-09').flush(summary);
    http.expectOne('/api/payroll/variables?period=2026-09').flush(variables);
  }

  async function setup(payslips: Payslip[] = [], summary = EMPTY) {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date(2026, 9, 29)); // 29 octobre 2026 → on paie septembre
    signInAs('ADMIN');
    TestBed.configureTestingModule({ imports: [PayrollPage], providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(PayrollPage);
    const el = fixture.nativeElement as HTMLElement;
    http.expectOne('/api/employees').flush([UN]);
    flushMonth(payslips, summary);
    await fixture.whenStable();
    const button = (text: string) => [...el.querySelectorAll('button')].find((b) => b.textContent?.trim() === text)!;
    return { fixture, el, button };
  }

  it('runs last month and shows totals to the centime', async () => {
    const { fixture, el, button } = await setup();
    expect(el.querySelector('table.employees')?.textContent).toContain('Salarié Exemple Un');
    button('Lancer la paie du mois').click();
    http.expectOne({ method: 'POST', url: '/api/payroll/runs?period=2026-09' }).flush({ created: 2, skipped: 1, payslips: [] });
    // 0,10 + 0,20 ne doit pas donner 0,30000000000000004 : on additionne en centimes.
    flushMonth(
      [slip(1, 'A', '10000.10', '514.80', '8979.10', '11772.70'), slip(2, 'B', '3000.20', '0.00', '2792.20', '3644.30')],
      EMPTY,
    );
    await fixture.whenStable();
    expect(el.querySelector('[role="status"]')?.textContent).toContain('2 bulletin(s) créé(s), 1 salarié(s) déjà payé(s)');
    expect(el.querySelector('table.payslips tfoot')?.textContent).toMatch(/13000\.30.*514\.80.*11771\.30.*15417\.00/s);
  });

  it('creates an employee and refuses a bad salary without calling the server', async () => {
    const { fixture, el, button } = await setup();
    button('Ajouter un salarié').click();
    await fixture.whenStable();
    const set = (name: string, value: string) => {
      const input = el.querySelector<HTMLInputElement>(`[formControlName="${name}"]`)!;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    };
    set('name', 'Salarié Exemple Deux');
    const hired = el.querySelector<HTMLInputElement>('app-date-field[formControlName="hiredOn"] input[type="text"]')!;
    hired.value = '01/02/2024';
    hired.dispatchEvent(new Event('input'));
    hired.dispatchEvent(new Event('blur'));
    set('baseSalary', '4000,50');
    el.querySelector('form[aria-label="Fiche salarié"]')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('2 décimales au plus');
    http.expectNone('/api/employees');

    set('baseSalary', '4000.50');
    el.querySelector('form[aria-label="Fiche salarié"]')!.dispatchEvent(new Event('submit'));
    const req = http.expectOne({ method: 'POST', url: '/api/employees' });
    expect(req.request.body).toMatchObject({ name: 'Salarié Exemple Deux', baseSalary: '4000.50', dependents: 0, active: true });
    req.flush({ ...UN, id: 2, name: 'Salarié Exemple Deux' });
    http.expectOne('/api/employees').flush([UN]);
    await fixture.whenStable();
    expect(el.querySelector('[role="status"]')?.textContent).toContain('Fiche de Salarié Exemple Deux enregistrée.');
  });

  it('shows the server message when the month has not started', async () => {
    const { fixture, el, button } = await setup();
    button('Lancer la paie du mois').click();
    http
      .expectOne({ method: 'POST', url: '/api/payroll/runs?period=2026-09' })
      .flush({ message: "On ne paie pas un mois qui n'a pas commencé." }, { status: 409, statusText: 'Conflict' });
    await fixture.whenStable();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain("n'a pas commencé");
  });

  it('pays the salaries then remits CNSS and IR on the chosen day', async () => {
    const { fixture, el, button } = await setup([slip(1, 'A', '10000.00', '514.80', '8979.00', '11772.60')], SUMMARY);
    expect(el.querySelector('section[aria-label="Déclarations et paiements du mois"]')?.textContent).toMatch(
      /8979\.00 à payer.*avant le 10\/10\/2026.*2278\.80.*avant le 31\/10\/2026.*514\.80/s,
    );
    const day = el.querySelector<HTMLInputElement>('section app-date-field input[type="text"]')!;
    day.value = '01/10/2026';
    day.dispatchEvent(new Event('input'));
    day.dispatchEvent(new Event('blur'));

    button('Payer les salaires').click();
    http.expectOne({ method: 'POST', url: '/api/payroll/pay?period=2026-09&date=2026-10-01' }).flush({ paid: 1, amount: '8979.00' });
    flushMonth([{ ...slip(1, 'A', '10000.00', '514.80', '8979.00', '11772.60'), paidOn: '2026-10-01' }], {
      ...SUMMARY,
      netToPay: '0.00',
    });
    await fixture.whenStable();
    expect(el.querySelector('[role="status"]')?.textContent).toContain('1 salaire(s) payé(s) : 8979.00 DH virés.');
    expect(el.querySelector('table.payslips tbody')?.textContent).toContain('01/10/2026');

    button('Verser la CNSS').click();
    http.expectOne({ method: 'POST', url: '/api/payroll/remit?period=2026-09&kind=CNSS&date=2026-10-01' }).flush({ paid: 1, amount: '2278.80' });
    flushMonth([], { ...SUMMARY, netToPay: '0.00', cnssPaidOn: '2026-10-01' });
    await fixture.whenStable();
    expect(el.querySelector('[role="status"]')?.textContent).toContain('CNSS versé(e) : 2278.80 DH.');
    expect(el.querySelector('section[aria-label="Déclarations et paiements du mois"]')?.textContent).toContain('Versée le 01/10/2026');
  });

  it('flags a remittance paid after its deadline', async () => {
    // 29/10 : la CNSS de septembre (avant le 10/10) est en retard ; l'IR (avant le 31/10) ne l'est pas encore.
    const { el } = await setup([slip(1, 'A', '10000.00', '514.80', '8979.00', '11772.60')], SUMMARY);
    const rows = el.querySelectorAll('section table.summary tbody tr');
    expect(rows[1].textContent).toContain('en retard');
    expect(rows[2].textContent).not.toContain('en retard');
  });

  it('saves the variable items of an employee before the payroll', async () => {
    const { fixture, el } = await setup();
    const set = (name: string, value: string) => {
      const input = el.querySelector<HTMLInputElement>(`table.variables input[name="${name}"]`)!;
      input.value = value;
    };
    set('absenceDays', '2');
    set('overtimeHours', '10');
    set('bonus', '');
    el.querySelector<HTMLButtonElement>('button[aria-label="Enregistrer les éléments de Salarié Exemple Un"]')!.click();
    const req = http.expectOne({ method: 'PUT', url: '/api/payroll/variables/1?period=2026-09' });
    expect(req.request.body).toEqual({ absenceDays: '2', overtimeHours: '10', bonus: '0' }); // case vide = 0
    req.flush({ ...VARS[0], absenceDays: '2', overtimeHours: '10' });
    await fixture.whenStable();
    expect(el.querySelector('[role="status"]')?.textContent).toContain('Éléments de Salarié Exemple Un enregistrés.');
  });

  it('shows field errors and locks the items of a paid month', async () => {
    const { fixture, el } = await setup([], EMPTY);
    el.querySelector<HTMLButtonElement>('button[aria-label="Enregistrer les éléments de Salarié Exemple Un"]')!.click();
    http
      .expectOne({ method: 'PUT', url: '/api/payroll/variables/1?period=2026-09' })
      .flush({ absenceDays: "Jours d'absence : 26 au plus." }, { status: 400, statusText: 'Bad Request' });
    await fixture.whenStable();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('26 au plus');
  });

  it('disables the items once the payslip is made', async () => {
    TestBed.resetTestingModule();
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date(2026, 9, 29));
    signInAs('ADMIN');
    TestBed.configureTestingModule({ imports: [PayrollPage], providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(PayrollPage);
    const el = fixture.nativeElement as HTMLElement;
    http.expectOne('/api/employees').flush([UN]);
    flushMonth([], EMPTY, [{ ...VARS[0], locked: true }]);
    await fixture.whenStable();
    expect(el.querySelector<HTMLInputElement>('table.variables input[name="bonus"]')!.disabled).toBe(true);
    expect(el.querySelector('table.variables')?.textContent).toContain('Bulletin fait');
  });
});
