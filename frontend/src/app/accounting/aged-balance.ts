import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { catchError, of, switchMap } from 'rxjs';
import { saveFile } from '../download';
import { Icon } from '../icon';
import { AccountingService, AgedBalance, AgedSide } from './accounting.service';

// Balance âgée : qui doit combien, et depuis combien de temps (clients) ; ce qu'on doit et à qui (fournisseurs).
@Component({
  selector: 'app-aged-balance',
  imports: [DatePipe, Icon],
  templateUrl: './aged-balance.html',
  styleUrl: './accounting.css',
})
export class AgedBalancePage {
  private readonly accounting = inject(AccountingService);

  protected readonly side = signal<AgedSide>('CLIENTS');
  protected readonly balance = signal<AgedBalance | null>(null);
  protected readonly error = signal('');

  constructor() {
    toObservable(this.side)
      .pipe(
        switchMap((side) =>
          this.accounting.agedBalance(side).pipe(
            catchError(() => {
              this.error.set('Impossible de calculer la balance âgée.');
              return of(null);
            }),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((b) => {
        if (b) this.error.set('');
        this.balance.set(b);
      });
  }

  // La dernière colonne (plus de 90 jours) est celle qui inquiète : on la met en évidence quand elle n'est pas vide.
  protected late(amount: string, index: number) {
    return index === 4 && amount !== '0.00';
  }

  protected exportCsv() {
    const side = this.side();
    this.accounting.agedBalanceCsv(side).subscribe({
      next: (blob) => saveFile(blob, `balance-agee-${side.toLowerCase()}.csv`),
      error: () => this.error.set("L'export a échoué."),
    });
  }
}
