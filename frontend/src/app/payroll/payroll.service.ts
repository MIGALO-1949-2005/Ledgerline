import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';

// Montants en texte (« 8979.00 ») : calculés par le serveur, l'écran ne fait que les afficher.
export interface Employee {
  id: number;
  name: string;
  jobTitle: string | null;
  cnssNumber: string | null;
  hiredOn: string;
  baseSalary: string;
  dependents: number;
  active: boolean;
}

export type EmployeeRequest = Omit<Employee, 'id'>;

export interface Payslip {
  id: number;
  employeeId: number;
  period: string;
  employeeName: string;
  jobTitle: string | null;
  cnssNumber: string | null;
  dependents: number;
  gross: string;
  cnss: string;
  ipe: string;
  amo: string;
  professionalExpenses: string;
  taxableIncome: string;
  irBeforeFamily: string;
  familyDeduction: string;
  ir: string;
  net: string;
  employerCnss: string;
  employerIpe: string;
  employerAmo: string;
  familyAllowance: string;
  trainingTax: string;
  employerCost: string;
  paidOn: string | null; // jour du virement du net (null = pas encore payé)
  // Le détail du brut : base − absences + heures sup. + prime.
  baseSalary: string;
  absenceDays: string;
  absenceDeduction: string;
  overtimeHours: string;
  overtimePay: string;
  bonus: string;
}

// Éléments variables d'un salarié pour un mois ; locked = bulletin déjà fait, plus de changement.
export interface Variables {
  employeeId: number;
  employeeName: string;
  baseSalary: string;
  absenceDays: string;
  overtimeHours: string;
  bonus: string;
  locked: boolean;
}

// Ce que le mois doit encore, et avant quand (CNSS avant le 10 du mois suivant, IR avant la fin du mois suivant).
export interface MonthSummary {
  period: string;
  payslips: number;
  gross: string;
  net: string;
  netToPay: string;
  cnssDue: string;
  cnssDeadline: string;
  cnssPaidOn: string | null;
  irDue: string;
  irDeadline: string;
  irPaidOn: string | null;
}

@Injectable({ providedIn: 'root' })
export class PayrollService {
  private readonly http = inject(HttpClient);

  employees() {
    return this.http.get<Employee[]>('/api/employees');
  }

  create(employee: EmployeeRequest) {
    return this.http.post<Employee>('/api/employees', employee);
  }

  update(id: number, employee: EmployeeRequest) {
    return this.http.put<Employee>(`/api/employees/${id}`, employee);
  }

  // period : « 2026-10 ».
  payslips(period: string) {
    return this.http.get<Payslip[]>('/api/payroll', { params: { period } });
  }

  run(period: string) {
    return this.http.post<{ created: number; skipped: number; payslips: Payslip[] }>('/api/payroll/runs', null, {
      params: { period },
    });
  }

  variables(period: string) {
    return this.http.get<Variables[]>('/api/payroll/variables', { params: { period } });
  }

  setVariables(period: string, employeeId: number, v: { absenceDays: string; overtimeHours: string; bonus: string }) {
    return this.http.put<Variables>(`/api/payroll/variables/${employeeId}`, v, { params: { period } });
  }

  summary(period: string) {
    return this.http.get<MonthSummary>('/api/payroll/summary', { params: { period } });
  }

  // Virer les nets du mois pas encore payés.
  pay(period: string, date: string) {
    return this.http.post<{ paid: number; amount: string }>('/api/payroll/pay', null, { params: { period, date } });
  }

  // Verser à la CNSS ou à l'État ce que le mois leur doit (une seule fois).
  remit(period: string, kind: 'CNSS' | 'IR', date: string) {
    return this.http.post<{ paid: number; amount: string }>('/api/payroll/remit', null, { params: { period, kind, date } });
  }

  pdf(id: number) {
    return this.http.get(`/api/payroll/${id}/pdf`, { responseType: 'blob' });
  }
}
