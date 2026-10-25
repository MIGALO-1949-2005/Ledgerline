import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { Role } from '../auth/auth.service';
import { Orders } from '../sales/orders';
import { signInAs } from '../testing';
import { InvoiceDetail } from './invoice-detail';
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
  lines: [
    { position: 1, reference: 'EX-01', name: 'Produit', unit: 'M2', quantity: '35', unitPrice: '85.00', vatRate: '20.00', totalExclVat: '2975.00' },
  ],
  vatByRate: [{ rate: '20', base: '3010.00', vat: '602.00' }],
  totalExclVat: '3010.00',
  totalVat: '602.00',
  payments: [{ id: 1, amount: '1000.00', paidOn: '2026-10-25', method: 'VIREMENT', reference: 'VIR-01' }],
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
    it('lists invoices, counts the late ones and filters what is left to collect', async () => {
      configure('ADMIN', Invoices);
      const fixture = TestBed.createComponent(Invoices);
      const el = fixture.nativeElement as HTMLElement;
      http.expectOne('/api/invoices').flush([
        { ...SUMMARY, overdue: true },
        { ...SUMMARY, id: 7, number: 'FAC-00007', status: 'PAYEE', remaining: '0.00' },
      ]);
      await fixture.whenStable();
      expect(el.textContent).toContain('1 facture(s) en retard');
      expect(el.querySelectorAll('tbody tr').length).toBe(2);

      const box = el.querySelector<HTMLInputElement>('input[type="checkbox"]')!;
      box.checked = true;
      box.dispatchEvent(new Event('change'));
      await fixture.whenStable();
      expect(el.querySelectorAll('tbody tr').length).toBe(1);
      expect(el.querySelector('tbody')?.textContent).toContain('En retard');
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
      post.flush({ ...INVOICE, summary: { ...SUMMARY, status: 'PAYEE', paid: '3612.00', remaining: '0.00' } });
      await fixture.whenStable();
      expect(el.querySelector('[role="status"]')?.textContent).toContain('Paiement enregistré.');
      expect(el.querySelector('form')).toBeNull();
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

    it('lets a magasinier read the invoice but not record payments', async () => {
      const { el } = await setup('MAGASINIER');
      expect(el.textContent).toContain('FAC-00006');
      expect(el.querySelector('form')).toBeNull();
    });
  });

  describe('Orders → invoice', () => {
    const ORDERS = [
      { id: 38, number: 'CMD-00038', quoteId: 44, quoteNumber: 'DEV-00044', partnerName: 'Gamma', createdAt: '2026-10-25', totalInclVat: '3612.00', totalExclVat: '3010.00', costOfGoods: null, margin: null, marginRate: null },
      { id: 39, number: 'CMD-00039', quoteId: 45, quoteNumber: 'DEV-00045', partnerName: 'Alpha', createdAt: '2026-10-25', totalInclVat: '10.00', totalExclVat: '8.33', costOfGoods: null, margin: null, marginRate: null },
    ];

    async function setup(role: Role) {
      configure(role, Orders);
      const fixture = TestBed.createComponent(Orders);
      http.expectOne('/api/orders').flush(ORDERS);
      http.expectOne('/api/invoices').flush([SUMMARY]);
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
});
