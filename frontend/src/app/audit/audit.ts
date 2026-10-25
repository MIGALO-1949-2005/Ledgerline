import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { AuditEvent, AuditService } from './audit.service';

// Qui a fait quoi et quand : lecture seule, réservée à l'admin (garde ici, vraie règle dans SecurityConfig).
@Component({
  selector: 'app-audit',
  imports: [DatePipe],
  templateUrl: './audit.html',
  styleUrl: '../invoicing/invoicing.css',
})
export class Audit {
  protected readonly events = signal<AuditEvent[]>([]);
  protected readonly error = signal('');

  constructor() {
    inject(AuditService)
      .latest()
      .subscribe({
        next: (list) => this.events.set(list),
        error: () => this.error.set('Impossible de charger le journal.'),
      });
  }
}
