import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { Role } from '../auth/auth.service';
import { Orders } from '../sales/orders';
import { signInAs } from '../testing';
import { InvoiceDetail } from './invoice-detail';
import { Effects } from './effects';
import { Reminders } from './reminders';
import { Invoices } from './invoices';
import { Invoice, InvoiceSummary } from './invoicing.service';

const SUMMARY: InvoiceSummary = {
  id: 6,
  number: 'FAC-00006',
  orderId: 38,
  orderNumber: 'CMD-00038',
  partnerName: 'Client Exemple Gamma',
  issuedOn: '2026-10-25',
  dueOn: '2026-11-24',
  totalInclVat: '3612.00',
  paid: '1000.00',
  remaining: '2612.00',
  status: 'PARTIELLE',
  overdue: false,
};

const INVOICE: Invoice = {
  summary: SUMMARY,
  partnerIce: '000000000000042', // ICE fictif
  deliveryRefs: null,
  totalInWords: 'Trois mille six cent douze dirhams',
  lines: [
    { position: 1, reference: 'EX-01', name: 'Produit', unit: 'M2', quantity: '35', unitPrice: '85.00', vatRate: '20.00', totalExclVat: '2975.00' },
  ],
  vatByRate: [{ rate: '20', base: '3010.00', vat: '602.00' }],
  totalExclVat: '3010.00',
  totalVat: '602.00',
  payments: [
    { id: 1, amount: '1000.00', paidOn: '2026-10-25', method: 'VIREMENT', reference: 'VIR-01', effectStatus: null, dueOn: null, settledOn: null },
  ],
  creditNote: null,
  reminders: [],
};

// Facture non payée et en retard : on peut l'annuler par un avoir, ou la relancer.
const UNPAID_LATE: Invoice = {
  ...INVOICE,
  summary: { ...SUMMARY, status: 'NON_PAYEE', paid: '0.00', remaining: '3612.00', overdue: true },
  payments: [],
};

describe('Facturation', () => {
  let http: HttpTestingController;

  function configure(role: Role, component: unknown) {
    signInAs(role);
    TestBed.configureTestingModule({
      imports: [component as never],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
  }

  afterEach(() => sessionStorage.clear());

  describe('Invoices', () => {
    // Une page telle que le serveur la renvoie.
    const page = (content: InvoiceSummary[], index = 0, totalPages = 3) => ({
      content,
      page: index,
      size: 20,
      totalElements: totalPages * 20,
      totalPages,
    });
    const list = () => http.expectOne((r) => r.url === '/api/invoices');
    const debounce = () => new Promise((resolve) => setTimeout(resolve, 350));

    async function setup() {
      configure('ADMIN', Invoices);
      const fixture = TestBed.createComponent(Invoices);
      const el = fixture.nativeElement as HTMLElement;
      await fixture.whenStable();
      const first = list();
      expect(first.request.params.toString()).toBe('sort=number&dir=desc&page=0&size=20');
      first.flush(page([SUMMARY, { ...SUMMARY, id: 7, number: 'FAC-00007', status: 'PAYEE', remaining: '0.00' }]));
      http.expectOne('/api/reminders').flush([{ invoiceId: 6 }]);
      await fixture.whenStable();
      return { fixture, el };
    }

    it('shows the page sent by the server and the late count', async () => {
      const { el } = await setup();
      expect(el.textContent).toContain('1 facture(s) en retard');
      expect(el.querySelectorAll('tbody tr').length).toBe(2);
      expect(el.querySelector('.pager')?.textContent).toContain('Page 1 sur 3 (60 résultat(s))');
    });

    it('sends the filters to the server and goes back to page 1', async () => {
      const { fixture, el } = await setup();
      el.querySelector<HTMLButtonElement>('.pager button:last-child')!.click();
      await fixture.whenStable();
      list().flush(page([SUMMARY], 1));
      await fixture.whenStable();

      const status = el.querySelector<HTMLSelectElement>('select[formControlName="status"]')!;
      status.value = 'TO_COLLECT';
      status.dispatchEvent(new Event('change'));
      const q = el.querySelector<HTMLInputElement>('input[formControlName="q"]')!;
      q.value = ' gamma ';
      q.dispatchEvent(new Event('input'));
      await debounce();
      await fixture.whenStable();
      const req = list(); // une seule requête après la frappe, pas une par lettre
      expect(req.request.params.getAll('status')).toEqual(['NON_PAYEE', 'PARTIELLE']);
      expect(req.request.params.get('q')).toBe('gamma');
      expect(req.request.params.get('page')).toBe('0');
      req.flush(page([], 0, 0));
      await fixture.whenStable();
      expect(el.querySelector('tbody')?.textContent).toContain('Aucune facture ne correspond');
      expect(el.querySelector('.pager')).toBeNull(); // pas de « Page 0 sur 0 »
    });

    it('sorts by a column, then reverses it on a second click', async () => {
      const { fixture, el } = await setup();
      const header = () => el.querySelectorAll('th')[5];
      header().querySelector('button')!.click();
      await fixture.whenStable();
      let req = list();
      expect([req.request.params.get('sort'), req.request.params.get('dir')]).toEqual(['totalInclVat', 'asc']);
      req.flush(page([SUMMARY]));
      await fixture.whenStable();
      expect(header().getAttribute('aria-sort')).toBe('ascending');

      header().querySelector('button')!.click();
      await fixture.whenStable();
      req = list();
      expect(req.request.params.get('dir')).toBe('desc');
      req.flush(page([SUMMARY]));
    });

    it('exports the filtered list as a CSV file', async () => {
      const { el } = await setup();
      URL.createObjectURL = vi.fn(() => 'blob:csv');
      URL.revokeObjectURL = vi.fn();
      const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
      [...el.querySelectorAll('button')].find((b) => b.textContent?.includes('CSV'))!.click();
      const req = http.expectOne((r) => r.url === '/api/invoices/export');
      expect(req.request.params.has('page')).toBe(false); // toutes les lignes, pas seulement la page affichée
      req.flush(new Blob(['Numéro;Client']));
      expect(click).toHaveBeenCalled();
      click.mockRestore();
    });
  });

  describe('InvoiceDetail', () => {
    async function setup(role: Role, invoice: Invoice = INVOICE) {
      configure(role, InvoiceDetail);
      const fixture = TestBed.createComponent(InvoiceDetail);
      fixture.componentRef.setInput('id', 6);
      fixture.detectChanges();
      http.expectOne('/api/invoices/6').flush(invoice);
      await fixture.whenStable();
      return { fixture, el: fixture.nativeElement as HTMLElement };
    }

    it('shows VAT by rate, payments and offers the remaining amount', async () => {
      const { el } = await setup('COMMERCIAL');
      expect(el.textContent).toContain('(ICE 000000000000042)');
      expect(el.querySelector('.in-words')?.textContent).toContain('Trois mille six cent douze dirhams TTC.');
      expect(el.querySelector('table.vat')?.textContent).toContain('602.00');
      expect(el.textContent).toContain('VIR-01');
      expect(el.querySelector<HTMLInputElement>('input[formControlName="amount"]')!.value).toBe('2612.00');
    });

    it('records a payment and shows the new balance', async () => {
      const { fixture, el } = await setup('COMMERCIAL');
      el.querySelector('form')!.dispatchEvent(new Event('submit'));
      const post = http.expectOne({ method: 'POST', url: '/api/invoices/6/payments' });
      expect(post.request.body.amount).toBe('2612.00');
      expect(post.request.body.method).toBe('VIREMENT');
      expect(post.request.body.dueOn).toBeNull(); // un virement n'a pas d'échéance
      post.flush({ ...INVOICE, summary: { ...SUMMARY, status: 'PAYEE', paid: '3612.00', remaining: '0.00' } });
      await fixture.whenStable();
      expect(el.querySelector('[role="status"]')?.textContent).toContain('Paiement enregistré.');
      expect(el.querySelector('form')).toBeNull();
    });

    it('asks for a due date for an LCN, and sends it', async () => {
      const { fixture, el } = await setup('COMMERCIAL');
      const method = el.querySelector<HTMLSelectElement>('select[formControlName="method"]')!;
      expect(el.querySelector('[formControlName="dueOn"]')).toBeNull(); // virement : pas d'échéance
      method.value = 'LCN';
      method.dispatchEvent(new Event('change'));
      await fixture.whenStable();

      el.querySelector('form')!.dispatchEvent(new Event('submit'));
      await fixture.whenStable();
      http.expectNone({ method: 'POST' });
      expect(el.querySelector('[role="alert"]')?.textContent).toContain("Une LCN a toujours une date d'échéance.");

      const due = el.querySelector<HTMLInputElement>('app-date-field[formControlName="dueOn"] input[type="text"]')!;
      due.value = '31/12/2026';
      due.dispatchEvent(new Event('input'));
      due.dispatchEvent(new Event('blur'));
      el.querySelector('form')!.dispatchEvent(new Event('submit'));
      const post = http.expectOne({ method: 'POST', url: '/api/invoices/6/payments' });
      expect(post.request.body).toMatchObject({ method: 'LCN', dueOn: '2026-12-31' });
      post.flush({
        ...INVOICE,
        payments: [
          ...INVOICE.payments,
          { id: 2, amount: '2612.00', paidOn: '2026-10-26', method: 'LCN', reference: null, effectStatus: 'EN_PORTEFEUILLE', dueOn: '2026-12-31', settledOn: null },
        ],
      });
      await fixture.whenStable();
      expect(el.querySelector('[data-effect="EN_PORTEFEUILLE"]')?.textContent).toContain('En portefeuille');
      expect(el.textContent).toContain('échéance 31/12/2026');
    });

    it('shows why the server refuses a payment', async () => {
      const { fixture, el } = await setup('COMMERCIAL');
      el.querySelector('form')!.dispatchEvent(new Event('submit'));
      http
        .expectOne('/api/invoices/6/payments')
        .flush({ message: 'Paiement trop élevé : il reste 2612.00 à payer sur FAC-00006.' }, { status: 409, statusText: 'Conflict' });
      await fixture.whenStable();
      expect(el.querySelector('[role="alert"]')?.textContent).toContain('Paiement trop élevé');
    });

    it('downloads the invoice as a PDF', async () => {
      const { el } = await setup('MAGASINIER');
      URL.createObjectURL = vi.fn(() => 'blob:facture');
      URL.revokeObjectURL = vi.fn();
      const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
      [...el.querySelectorAll('button')].find((b) => b.textContent?.includes('PDF'))!.click();
      http.expectOne('/api/invoices/6/pdf').flush(new Blob(['%PDF-'], { type: 'application/pdf' }));
      expect(click).toHaveBeenCalled();
      click.mockRestore();
    });

    it('cancels an unpaid invoice by a credit note, only after confirming', async () => {
      const { fixture, el } = await setup('COMMERCIAL', UNPAID_LATE);
      const button = (text: string) => [...el.querySelectorAll('button')].find((b) => b.textContent?.includes(text));
      button('Annuler par un avoir')!.click();
      await fixture.whenStable();
      http.expectNone({ method: 'POST' }); // un premier clic ne fait rien d'irréversible

      const reason = el.querySelector<HTMLInputElement>('input[placeholder^="Erreur"]')!;
      reason.value = 'Commande annulée';
      reason.dispatchEvent(new Event('input'));
      button("Confirmer l'avoir")!.click();
      const post = http.expectOne({ method: 'POST', url: '/api/invoices/6/credit-note' });
      expect(post.request.body).toEqual({ reason: 'Commande annulée' });
      post.flush({
        ...UNPAID_LATE,
        summary: { ...UNPAID_LATE.summary, status: 'ANNULEE', remaining: '0.00', overdue: false },
        creditNote: { number: 'AV-00004', issuedOn: '2026-10-25', reason: 'Commande annulée', totalInclVat: '3612.00' },
      });
      await fixture.whenStable();
      expect(el.querySelector('.credit')?.textContent).toContain('AV-00004');
      expect(el.querySelector('[role="status"]')?.textContent).toContain("annulée par l'avoir AV-00004");
      expect(button('Enregistrer le paiement')).toBeUndefined();
    });

    it('does not offer a credit note once something is paid', async () => {
      const { el } = await setup('COMMERCIAL'); // INVOICE : acompte de 1000.00
      expect(el.textContent).not.toContain('Annuler par un avoir');
    });

    it('sends the next reminder of a late invoice and downloads its letter', async () => {
      const { fixture, el } = await setup('COMMERCIAL', UNPAID_LATE);
      URL.createObjectURL = vi.fn(() => 'blob:relance');
      URL.revokeObjectURL = vi.fn();
      const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
      [...el.querySelectorAll('button')].find((b) => b.textContent?.includes('relance suivante'))!.click();
      http
        .expectOne({ method: 'POST', url: '/api/invoices/6/reminders' })
        .flush({ ...UNPAID_LATE, reminders: [{ level: 1, title: 'Rappel', sentOn: '2026-10-25' }] });
      http.expectOne('/api/invoices/6/reminders/1/pdf').flush(new Blob(['%PDF-']));
      await fixture.whenStable();
      expect(el.querySelector('.reminders')?.textContent).toContain('Rappel envoyé(e)');
      expect(click).toHaveBeenCalled();
      click.mockRestore();
    });

    it('lets a magasinier read the invoice but not record payments', async () => {
      const { el } = await setup('MAGASINIER');
      expect(el.textContent).toContain('FAC-00006');
      expect(el.querySelector('form')).toBeNull();
    });
  });

  describe('Orders → invoice', () => {
    const ORDERS = [
      { id: 38, number: 'CMD-00038', quoteId: 44, quoteNumber: 'DEV-00044', partnerName: 'Gamma', createdAt: '2026-10-25', totalInclVat: '3612.00', totalExclVat: '3010.00', costOfGoods: null, margin: null, marginRate: null, invoices: [{ id: 6, number: 'FAC-00006' }], delivery: 'AUCUNE', stockAtDelivery: false },
      { id: 39, number: 'CMD-00039', quoteId: 45, quoteNumber: 'DEV-00045', partnerName: 'Alpha', createdAt: '2026-10-25', totalInclVat: '10.00', totalExclVat: '8.33', costOfGoods: null, margin: null, marginRate: null, invoices: [], delivery: 'AUCUNE', stockAtDelivery: false },
    ];

    async function setup(role: Role) {
      configure(role, Orders);
      const fixture = TestBed.createComponent(Orders);
      http.expectOne('/api/orders').flush(ORDERS); // la facture vient avec la commande : plus besoin de toute la liste
      await fixture.whenStable();
      return { fixture, el: fixture.nativeElement as HTMLElement };
    }

    it('links invoiced orders and bills the others', async () => {
      const { el } = await setup('COMMERCIAL');
      const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      const rows = el.querySelectorAll('tbody tr');
      expect(rows[0].textContent).toContain('FAC-00006');

      rows[1].querySelector('button')!.click();
      http.expectOne({ method: 'POST', url: '/api/orders/39/invoice' }).flush({ ...INVOICE, summary: { ...SUMMARY, id: 8 } });
      expect(navigate).toHaveBeenCalledWith(['/invoices', 8]);
    });

    it('does not offer billing to a magasinier', async () => {
      const { el } = await setup('MAGASINIER');
      expect(el.querySelector('tbody button')).toBeNull();
      expect(el.querySelectorAll('tbody tr')[1].textContent).toContain('À facturer');
    });
  });

  describe('Reminders', () => {
    const ROWS = [
      { invoiceId: 6, number: 'FAC-00006', partnerName: 'Gamma', dueOn: '2026-09-01', daysLate: 54, remaining: '2612.00', lastReminder: null, nextReminder: 'Rappel' },
      { invoiceId: 9, number: 'FAC-00009', partnerName: 'Alpha', dueOn: '2026-09-20', daysLate: 35, remaining: '10.00', lastReminder: { level: 3, title: 'Mise en demeure', sentOn: '2026-10-20' }, nextReminder: null },
    ];

    it('lists late invoices with their next reminder', async () => {
      configure('COMMERCIAL', Reminders);
      const fixture = TestBed.createComponent(Reminders);
      http.expectOne('/api/reminders').flush(ROWS);
      await fixture.whenStable();
      const rows = (fixture.nativeElement as HTMLElement).querySelectorAll('tbody tr');
      expect(rows[0].textContent).toContain('54 j');
      expect(rows[0].querySelector('button')?.textContent).toContain('Envoyer : Rappel');
      expect(rows[1].textContent).toContain('Mise en demeure déjà envoyée');
      expect(rows[1].querySelector('button')).toBeNull();
    });

    it('lets a magasinier see the list but not send reminders', async () => {
      configure('MAGASINIER', Reminders);
      const fixture = TestBed.createComponent(Reminders);
      http.expectOne('/api/reminders').flush(ROWS);
      await fixture.whenStable();
      expect((fixture.nativeElement as HTMLElement).querySelector('tbody button')).toBeNull();
    });
  });

  describe('Effects', () => {
    const CHEQUE = {
      paymentId: 11, invoiceId: 6, invoiceNumber: 'FAC-00006', partnerName: 'Gamma', method: 'CHEQUE', reference: 'CHQ-1',
      amount: '500.00', receivedOn: '2026-10-20', dueOn: '2026-10-20', status: 'EN_PORTEFEUILLE', settledOn: null, due: true,
    };
    const LCN = { ...CHEQUE, paymentId: 12, method: 'LCN', reference: 'LCN-1', dueOn: '2026-12-31', status: 'REMIS', due: false };
    const PORTFOLIO = { effects: [CHEQUE, LCN], inHand: '500.00', deposited: '500.00', bounced: '0.00' };

    async function setup(role: Role) {
      configure(role, Effects);
      const fixture = TestBed.createComponent(Effects);
      http.expectOne('/api/effects').flush(PORTFOLIO);
      await fixture.whenStable();
      return { fixture, el: fixture.nativeElement as HTMLElement };
    }

    const button = (row: Element, text: string) =>
      [...row.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith(text));

    it('lists effects by due date with only the allowed actions', async () => {
      const { el } = await setup('COMMERCIAL');
      const rows = el.querySelectorAll('tbody tr');
      expect(el.querySelector('.totals')?.textContent).toContain('En portefeuille : 500.00');
      expect(rows[0].textContent).toContain('Échu');
      expect(button(rows[0], 'Remettre')).toBeDefined();
      expect(button(rows[0], 'Encaissé')).toBeUndefined(); // pas avant la remise à la banque
      expect(button(rows[1], 'Encaissé')).toBeDefined();
    });

    it('deposits a cheque then reloads the portfolio', async () => {
      const { fixture, el } = await setup('COMMERCIAL');
      button(el.querySelectorAll('tbody tr')[0], 'Remettre')!.click();
      http.expectOne({ method: 'POST', url: '/api/effects/11/deposit' }).flush({ ...CHEQUE, status: 'REMIS' });
      http.expectOne('/api/effects').flush({ ...PORTFOLIO, effects: [{ ...CHEQUE, status: 'REMIS' }, LCN] });
      await fixture.whenStable();
      expect(el.querySelector('[role="status"]')?.textContent).toContain('remis à la banque');
    });

    it('declares a bounce only after a second click', async () => {
      const { fixture, el } = await setup('COMMERCIAL');
      const row = () => el.querySelectorAll('tbody tr')[1];
      button(row(), 'Impayé')!.click();
      await fixture.whenStable();
      http.expectNone({ method: 'POST' });
      button(row(), "Confirmer l'impayé")!.click();
      http.expectOne({ method: 'POST', url: '/api/effects/12/bounce' }).flush({ ...LCN, status: 'IMPAYE', settledOn: '2026-10-26' });
      http.expectOne('/api/effects').flush(PORTFOLIO);
      await fixture.whenStable();
      expect(el.querySelector('[role="status"]')?.textContent).toContain('la facture redevient à encaisser');
    });

    it('lets a magasinier read the portfolio without buttons', async () => {
      const { el } = await setup('MAGASINIER');
      expect(el.querySelector('tbody button')).toBeNull();
    });
  });
});
