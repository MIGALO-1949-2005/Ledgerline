import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { signInAs } from '../testing';
import { PayrollPage } from './payroll';
import { Employee, Payslip } from './payroll.service';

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
});

describe('PayrollPage', () => {
  let http: HttpTestingController;

  afterEach(() => {
    vi.useRealTimers();
    sessionStorage.clear();
  });

  async function setup(payslips: Payslip[] = []) {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date(2026, 9, 29)); // 29 octobre 2026 → on paie septembre
    signInAs('ADMIN');
    TestBed.configureTestingModule({ imports: [PayrollPage], providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(PayrollPage);
    const el = fixture.nativeElement as HTMLElement;
    http.expectOne('/api/employees').flush([UN]);
    http.expectOne('/api/payroll?period=2026-09').flush(payslips);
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
    http.expectOne('/api/payroll?period=2026-09').flush([
      slip(1, 'A', '10000.10', '514.80', '8979.10', '11772.70'),
      slip(2, 'B', '3000.20', '0.00', '2792.20', '3644.30'),
    ]);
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
    set('hiredOn', '2024-02-01');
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
});
