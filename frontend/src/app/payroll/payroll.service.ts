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

  pdf(id: number) {
    return this.http.get(`/api/payroll/${id}/pdf`, { responseType: 'blob' });
  }
}
