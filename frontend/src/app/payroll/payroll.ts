import { DatePipe, formatDate } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { DateField } from '../date-field/date-field';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { saveFile } from '../download';
import { Employee, MonthSummary, Payslip, PayrollService, Variables } from './payroll.service';
import { EmptyState } from '../empty';
import { Skeleton } from '../skeleton';

const AMOUNT = /^\d+(\.\d{1,2})?$/;

// Le mois dernier, au format « 2026-09 » : c'est en général le mois qu'on paie.
function lastMonth(): string {
  const d = new Date();
  d.setDate(1);
  d.setMonth(d.getMonth() - 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}

// Paie (admin) : les fiches salariés, la paie d'un mois, les bulletins et leur PDF. Données d'exemple uniquement.
@Component({
  selector: 'app-payroll',
  imports: [Skeleton, EmptyState, DateField, DatePipe, ReactiveFormsModule],
  templateUrl: './payroll.html',
  styleUrl: './payroll.css',
})
export class PayrollPage {
  private readonly payroll = inject(PayrollService);

  protected readonly employees = signal<Employee[] | null>(null);
  protected readonly editing = signal<Employee | 'new' | null>(null);
  protected readonly period = signal(lastMonth());
  protected readonly payslips = signal<Payslip[]>([]);
  protected readonly summary = signal<MonthSummary | null>(null);
  protected readonly variables = signal<Variables[]>([]);
  // Jour des paiements (virement des nets, versements CNSS et IR) : aujourd'hui par défaut.
  protected readonly payDay = signal(formatDate(new Date(), 'yyyy-MM-dd', 'en'));
  protected readonly status = signal('');
  protected readonly error = signal('');

  // Totaux du mois, en centimes (entiers) pour ne pas perdre de centime en additionnant.
  protected readonly totals = computed(() => {
    const cents = (field: keyof Payslip) =>
      this.payslips().reduce((sum, p) => sum + Math.round(Number(p[field]) * 100), 0);
    const text = (c: number) => (c / 100).toFixed(2);
    return { gross: text(cents('gross')), ir: text(cents('ir')), net: text(cents('net')), cost: text(cents('employerCost')) };
  });

  protected readonly form = inject(NonNullableFormBuilder).group({
    name: ['', [Validators.required, Validators.maxLength(150)]],
    jobTitle: ['', Validators.maxLength(100)],
    cnssNumber: ['', Validators.maxLength(20)],
    hiredOn: ['', Validators.required],
    baseSalary: ['', [Validators.required, Validators.pattern(AMOUNT)]],
    dependents: [0, [Validators.min(0), Validators.max(12)]],
    active: [true],
  });

  constructor() {
    this.loadEmployees();
    this.loadPayslips();
  }

  private loadEmployees() {
    this.payroll.employees().subscribe({
      next: (list) => this.employees.set(list),
      error: () => this.error.set('Impossible de charger les salariés.'),
    });
  }

  private loadPayslips() {
    this.payroll.payslips(this.period()).subscribe({ next: (list) => this.payslips.set(list) });
    this.payroll.summary(this.period()).subscribe({ next: (s) => this.summary.set(s) });
    this.payroll.variables(this.period()).subscribe({ next: (list) => this.variables.set(list) });
  }

  // Enregistre les trois cases d'une ligne. Le serveur contrôle les valeurs (jours ≤ 26, heures ≤ 100, prime ≥ 0).
  protected saveVariables(v: Variables, row: HTMLElement) {
    const value = (name: string) => row.querySelector<HTMLInputElement>(`input[name="${name}"]`)!.value.trim() || '0';
    this.clear();
    this.payroll
      .setVariables(this.period(), v.employeeId, {
        absenceDays: value('absenceDays'),
        overtimeHours: value('overtimeHours'),
        bonus: value('bonus'),
      })
      .subscribe({
        next: (saved) => {
          this.status.set(`Éléments de ${saved.employeeName} enregistrés.`);
          this.variables.update((list) => list.map((x) => (x.employeeId === saved.employeeId ? saved : x)));
        },
        error: (err: HttpErrorResponse) =>
          this.error.set(
            err.error?.message ??
              ([err.error?.absenceDays, err.error?.overtimeHours, err.error?.bonus].filter(Boolean).join(' ') ||
                'Éléments refusés.'),
          ),
      });
  }

  // Payé après la date limite, ou pas encore payé alors qu'elle est passée : la CNSS et la DGI comptent des majorations.
  protected late(deadline: string, paidOn: string | null) {
    return (paidOn ?? formatDate(new Date(), 'yyyy-MM-dd', 'en')) > deadline;
  }

  protected setPayDay(value: string) {
    if (value) this.payDay.set(value);
  }

  protected paySalaries() {
    this.clear();
    this.payroll.pay(this.period(), this.payDay()).subscribe({
      next: ({ paid, amount }) => {
        this.status.set(`${paid} salaire(s) payé(s) : ${amount} DH virés.`);
        this.loadPayslips();
      },
      error: (err: HttpErrorResponse) => this.error.set(err.error?.message ?? 'Paiement refusé.'),
    });
  }

  protected remit(kind: 'CNSS' | 'IR') {
    this.clear();
    this.payroll.remit(this.period(), kind, this.payDay()).subscribe({
      next: ({ amount }) => {
        this.status.set(`${kind === 'CNSS' ? 'CNSS' : 'IR'} versé(e) : ${amount} DH.`);
        this.loadPayslips();
      },
      error: (err: HttpErrorResponse) => this.error.set(err.error?.message ?? 'Versement refusé.'),
    });
  }

  protected edit(e: Employee | 'new') {
    this.editing.set(e);
    this.form.reset(
      e === 'new'
        ? { name: '', jobTitle: '', cnssNumber: '', hiredOn: '', baseSalary: '', dependents: 0, active: true }
        : { ...e, jobTitle: e.jobTitle ?? '', cnssNumber: e.cnssNumber ?? '' },
    );
  }

  protected save() {
    const e = this.editing();
    if (!e) return;
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      this.error.set('Nom, date d’embauche et salaire (2 décimales au plus) sont obligatoires ; 0 à 12 personnes à charge.');
      return;
    }
    this.clear();
    const value = this.form.getRawValue();
    const request = e === 'new' ? this.payroll.create(value) : this.payroll.update(e.id, value);
    request.subscribe({
      next: (saved) => {
        this.editing.set(null);
        this.status.set(`Fiche de ${saved.name} enregistrée.`);
        this.loadEmployees();
      },
      error: (err: HttpErrorResponse) => this.error.set(err.error?.message ?? 'Fiche refusée : vérifie les champs.'),
    });
  }

  protected setPeriod(value: string) {
    if (!value) return;
    this.period.set(value);
    this.loadPayslips();
  }

  protected run() {
    this.clear();
    this.payroll.run(this.period()).subscribe({
      next: ({ created, skipped }) => {
        this.status.set(
          `${created} bulletin(s) créé(s)` + (skipped ? `, ${skipped} salarié(s) déjà payé(s) ce mois-ci.` : '.'),
        );
        this.loadPayslips();
      },
      error: (err: HttpErrorResponse) => this.error.set(err.error?.message ?? 'La paie a échoué.'),
    });
  }

  protected downloadPdf(p: Payslip) {
    this.payroll.pdf(p.id).subscribe({
      next: (blob) => saveFile(blob, `bulletin-${p.period.slice(0, 7)}-${p.employeeId}.pdf`),
      error: () => this.error.set('Impossible de créer le PDF.'),
    });
  }

  private clear() {
    this.status.set('');
    this.error.set('');
  }
}
