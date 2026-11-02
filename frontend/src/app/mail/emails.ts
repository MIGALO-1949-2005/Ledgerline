import { DatePipe } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { catchError, of } from 'rxjs';
import { SentMail } from './send-email';

const STATUS_LABEL: Record<SentMail['status'], string> = {
  ENVOYE: 'Envoyé',
  SIMULE: 'Simulé (rien n’est parti)',
  ECHEC: 'Échec',
};

// Journal des e-mails (admin) : la preuve qu'un devis, une facture ou une relance est bien parti(e).
@Component({
  selector: 'app-emails',
  imports: [DatePipe],
  template: `
    <h2>E-mails</h2>
    <p class="hint">
      Les 200 derniers envois. Sans serveur d'e-mail configuré (le cas sur ton PC), les envois sont simulés : rien ne part,
      mais ils sont notés ici.
    </p>
    <table class="emails">
      <thead>
        <tr>
          <th scope="col">Date</th>
          <th scope="col">Document</th>
          <th scope="col">À</th>
          <th scope="col">Objet</th>
          <th scope="col">Par</th>
          <th scope="col">Statut</th>
        </tr>
      </thead>
      <tbody>
        @for (m of emails(); track m.id) {
          <tr>
            <td>{{ m.sentAt | date: 'dd/MM/yyyy HH:mm' }}</td>
            <td>{{ m.document }}</td>
            <td>{{ m.recipient }}</td>
            <td>{{ m.subject }}</td>
            <td>{{ m.sentBy }}</td>
            <td [class.error]="m.status === 'ECHEC'" [attr.title]="m.error">{{ statusLabel[m.status] }}</td>
          </tr>
        } @empty {
          <tr>
            <td colspan="6">Aucun e-mail envoyé pour l'instant.</td>
          </tr>
        }
      </tbody>
    </table>
  `,
  styles: `
    table {
      border-collapse: collapse;
    }
    th,
    td {
      border-bottom: 1px solid var(--color-line);
      padding: 0.4rem 0.8rem;
      text-align: left;
    }
    .hint {
      color: var(--color-muted);
    }
    .error {
      color: var(--color-danger);
    }
  `,
})
export class Emails {
  protected readonly statusLabel = STATUS_LABEL;
  protected readonly emails = toSignal(
    inject(HttpClient)
      .get<SentMail[]>('/api/emails')
      .pipe(catchError(() => of([] as SentMail[]))),
    { initialValue: [] as SentMail[] },
  );
}
