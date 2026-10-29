import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Component, inject, input, signal } from '@angular/core';

// Ce que le serveur note pour chaque envoi (voir la page « E-mails »).
export interface SentMail {
  id: number;
  sentAt: string;
  sentBy: string;
  recipient: string;
  subject: string;
  document: string;
  status: 'ENVOYE' | 'SIMULE' | 'ECHEC';
  error: string | null;
}

// Bouton « Envoyer par e-mail » d'un document : l'adresse vide = l'e-mail du client (fiche Contacts).
// url : la route d'envoi du document, ex. /api/invoices/12/email.
@Component({
  selector: 'app-send-email',
  template: `
    @if (open()) {
      <span class="send-email">
        <label>
          À
          <input
            type="email"
            [value]="to()"
            (input)="to.set($any($event.target).value)"
            placeholder="e-mail du client"
            aria-label="Adresse e-mail (vide = celle du client)"
          />
        </label>
        <button type="button" (click)="send()" [disabled]="busy()">{{ busy() ? 'Envoi…' : 'Envoyer' }}</button>
        <button type="button" (click)="open.set(false)">Annuler</button>
      </span>
    } @else {
      <button type="button" (click)="open.set(true)">{{ label() }}</button>
    }
    @if (result()) {
      <span role="status" class="ok"> {{ result() }}</span>
    }
    @if (error()) {
      <span role="alert" class="error"> {{ error() }}</span>
    }
  `,
})
export class SendEmail {
  private readonly http = inject(HttpClient);

  readonly url = input.required<string>();
  readonly label = input('Envoyer par e-mail');

  protected readonly open = signal(false);
  protected readonly to = signal('');
  protected readonly busy = signal(false);
  protected readonly result = signal('');
  protected readonly error = signal('');

  protected send() {
    this.busy.set(true);
    this.result.set('');
    this.error.set('');
    this.http.post<SentMail>(this.url(), { to: this.to().trim() }).subscribe({
      next: (m) => {
        this.busy.set(false);
        this.open.set(false);
        this.to.set('');
        this.result.set(
          m.status === 'ENVOYE'
            ? `Envoyé à ${m.recipient}.`
            : `Envoi simulé à ${m.recipient} (aucun serveur d'e-mail configuré : rien n'est parti).`,
        );
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        this.error.set(e.error?.message ?? e.error?.to ?? "L'e-mail n'a pas pu être envoyé.");
      },
    });
  }
}
