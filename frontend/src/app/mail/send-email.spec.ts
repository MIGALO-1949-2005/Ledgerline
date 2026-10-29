import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { signInAs } from '../testing';
import { Emails } from './emails';
import { SendEmail, SentMail } from './send-email';

const SENT: SentMail = {
  id: 1,
  sentAt: '2026-10-29T10:00:00Z',
  sentBy: 'admin@ledgerline.example',
  recipient: 'client@exemple.test',
  subject: 'Facture FAC-00006 – Exemple',
  document: 'FAC-00006',
  status: 'SIMULE',
  error: null,
};

describe('SendEmail', () => {
  let http: HttpTestingController;

  afterEach(() => sessionStorage.clear());

  async function setup() {
    TestBed.configureTestingModule({ imports: [SendEmail], providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SendEmail);
    fixture.componentRef.setInput('url', '/api/invoices/6/email');
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;
    const button = (text: string) => [...el.querySelectorAll('button')].find((b) => b.textContent?.trim() === text)!;
    return { fixture, el, button };
  }

  it("sends to the client's address when the field is left empty, and says it was simulated", async () => {
    const { fixture, el, button } = await setup();
    button('Envoyer par e-mail').click();
    await fixture.whenStable();
    button('Envoyer').click();
    const req = http.expectOne({ method: 'POST', url: '/api/invoices/6/email' });
    expect(req.request.body).toEqual({ to: '' });
    req.flush(SENT);
    await fixture.whenStable();
    expect(el.querySelector('[role="status"]')?.textContent).toContain('Envoi simulé à client@exemple.test');
    expect(el.querySelector('input')).toBeNull(); // le champ se referme
  });

  it('sends to a typed address and shows a refusal', async () => {
    const { fixture, el, button } = await setup();
    button('Envoyer par e-mail').click();
    await fixture.whenStable();
    const input = el.querySelector('input')!;
    input.value = ' achats@exemple.test ';
    input.dispatchEvent(new Event('input'));
    button('Envoyer').click();
    const req = http.expectOne({ method: 'POST', url: '/api/invoices/6/email' });
    expect(req.request.body).toEqual({ to: 'achats@exemple.test' });
    req.flush({ message: 'Adresse e-mail invalide : achats@exemple.test.' }, { status: 409, statusText: 'Conflict' });
    await fixture.whenStable();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('Adresse e-mail invalide');
  });

  it('says « envoyé » when a real server took it', async () => {
    const { fixture, el, button } = await setup();
    button('Envoyer par e-mail').click();
    await fixture.whenStable();
    button('Envoyer').click();
    http.expectOne('/api/invoices/6/email').flush({ ...SENT, status: 'ENVOYE' });
    await fixture.whenStable();
    expect(el.querySelector('[role="status"]')?.textContent).toContain('Envoyé à client@exemple.test.');
  });
});

describe('Emails', () => {
  afterEach(() => sessionStorage.clear());

  it('lists the log with readable statuses', async () => {
    signInAs('ADMIN');
    TestBed.configureTestingModule({ imports: [Emails], providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Emails);
    http.expectOne('/api/emails').flush([SENT, { ...SENT, id: 2, status: 'ECHEC', error: 'Relais refusé' }]);
    await fixture.whenStable();
    const rows = [...(fixture.nativeElement as HTMLElement).querySelectorAll('tbody tr')];
    expect(rows[0].textContent).toContain('FAC-00006');
    expect(rows[0].textContent).toContain('Simulé');
    expect(rows[1].querySelector('.error')?.getAttribute('title')).toBe('Relais refusé');
  });
});
