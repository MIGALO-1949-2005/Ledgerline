import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { Role } from '../auth/auth.service';
import { signInAs } from '../testing';
import { PurchaseDetail } from './purchase-detail';
import { Purchases } from './purchases';
import { Purchase, SupplierInvoice } from './purchasing.service';
import { SupplierInvoices } from './supplier-invoices';

const PURCHASE: Purchase = {
  id: 3,
  number: 'ACH-00003',
  supplierId: 2,
  supplierName: 'Fournisseur Exemple Beta',
  status: 'BROUILLON',
  createdAt: '2026-10-25T15:00:00+01:00',
  receivedAt: null,
  lines: [
    { position: 1, productId: 1, reference: 'EX-01', name: 'Tôle', unit: 'M2', quantity: '30', unitCost: '52.00', vatRate: '20.00', totalExclVat: '1560.00' },
  ],
  totalExclVat: '1560.00',
  totalVat: '312.00',
  totalInclVat: '1872.00',
};

const INVOICE: SupplierInvoice = {
  id: 1,
  number: 'FF-00001',
  supplierRef: 'FV-2026-001',
  supplierId: 2,
  supplierName: 'Fournisseur Exemple Beta',
  purchaseId: 3,
  purchaseNumber: 'ACH-00003',
  issuedOn: '2026-10-26',
  dueOn: '2026-12-25',
  totalExclVat: '1560.00',
  totalVat: '312.00',
  totalInclVat: '1872.00',
  paid: '0.00',
  remaining: '1872.00',
  status: 'NON_PAYEE',
  overdue: false,
  payments: [],
  credited: '0.00',
  creditNotes: [],
  returnable: [{ position: 1, reference: 'EX-TOLE-01', name: 'Tôle', unitCost: '52.00', received: '30', returned: '0' }],
};

describe('Achats', () => {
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

  describe('Purchases', () => {
    async function setup() {
      configure('MAGASINIER', Purchases);
      const fixture = TestBed.createComponent(Purchases);
      const el = fixture.nativeElement as HTMLElement;
      http.expectOne('/api/purchases').flush([PURCHASE]);
      http.expectOne('/api/partners').flush([
        { id: 1, type: 'CLIENT', name: 'Client Exemple Alpha' },
        { id: 2, type: 'SUPPLIER', name: 'Fournisseur Exemple Beta' },
      ]);
      http.expectOne('/api/products').flush([{ id: 1, reference: 'EX-01', name: 'Tôle', unit: 'M2' }, { id: 5, reference: 'EX-05', name: 'Vis', unit: 'PIECE' }]);
      await fixture.whenStable();
      const button = (text: string) => [...el.querySelectorAll('button')].find((b) => b.textContent?.includes(text))!;
      return { fixture, el, button };
    }

    function choose(select: HTMLSelectElement, index: number) {
      select.selectedIndex = index;
      select.dispatchEvent(new Event('change'));
    }

    function type(input: HTMLInputElement, value: string) {
      input.value = value;
      input.dispatchEvent(new Event('input'));
    }

    it('lists purchases and offers only suppliers', async () => {
      const { el } = await setup();
      expect(el.querySelector('tbody')?.textContent).toContain('ACH-00003');
      const options = [...el.querySelectorAll('select[formControlName="supplierId"] option')].map((o) => o.textContent);
      expect(options).toContain('Fournisseur Exemple Beta');
      expect(options).not.toContain('Client Exemple Alpha');
    });

    it('prefills one line per product in stock alert', async () => {
      const { fixture, el, button } = await setup();
      button('Préremplir').click();
      http.expectOne('/api/stock').flush([
        { productId: 1, reference: 'EX-01', name: 'Tôle', unit: 'M2', available: '15', minStock: '20', alert: 'BAS' },
        { productId: 5, reference: 'EX-05', name: 'Vis', unit: 'PIECE', available: '0', minStock: '0', alert: 'RUPTURE' },
        { productId: 9, reference: 'EX-09', name: 'OK', unit: 'PIECE', available: '50', minStock: '0', alert: null },
      ]);
      await fixture.whenStable();
      const quantities = [...el.querySelectorAll<HTMLInputElement>('input[formControlName="quantity"]')].map((i) => i.value);
      expect(quantities).toEqual(['20', '1']);
      expect(el.querySelector('[role="status"]')?.textContent).toContain('2 produit(s) en alerte');
    });

    it('creates the purchase then opens it', async () => {
      const { el } = await setup();
      const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      choose(el.querySelector('select[formControlName="supplierId"]')!, 1);
      choose(el.querySelector('select[formControlName="productId"]')!, 1);
      type(el.querySelector('input[formControlName="quantity"]')!, '30');
      type(el.querySelector('input[formControlName="unitCost"]')!, '52');
      el.querySelector('form')!.dispatchEvent(new Event('submit'));

      const post = http.expectOne({ method: 'POST', url: '/api/purchases' });
      expect(post.request.body).toEqual({ supplierId: 2, lines: [{ productId: 1, quantity: '30', unitCost: '52' }] });
      post.flush(PURCHASE);
      expect(navigate).toHaveBeenCalledWith(['/purchases', 3]);
    });

    it('refuses a line without a cost', async () => {
      const { fixture, el } = await setup();
      choose(el.querySelector('select[formControlName="supplierId"]')!, 1);
      choose(el.querySelector('select[formControlName="productId"]')!, 1);
      el.querySelector('form')!.dispatchEvent(new Event('submit'));
      await fixture.whenStable();
      http.expectNone({ method: 'POST' });
      expect(el.querySelector('[role="alert"]')?.textContent).toContain('un coût');
    });
  });

  describe('PurchaseDetail', () => {
    async function setup(role: Role, status: Purchase['status']) {
      configure(role, PurchaseDetail);
      const fixture = TestBed.createComponent(PurchaseDetail);
      fixture.componentRef.setInput('id', 3);
      fixture.detectChanges();
      http.expectOne('/api/purchases/3').flush({ ...PURCHASE, status });
      await fixture.whenStable();
      const el = fixture.nativeElement as HTMLElement;
      return { fixture, el, button: el.querySelector<HTMLButtonElement>('.actions button') };
    }

    it('receives a sent purchase and says the stock went up', async () => {
      const { fixture, el, button } = await setup('MAGASINIER', 'ENVOYEE');
      expect(button?.textContent).toContain('Réceptionner');
      button!.click();
      http.expectOne({ method: 'POST', url: '/api/purchases/3/receive' }).flush({ ...PURCHASE, status: 'RECUE', receivedAt: '2026-10-25T16:00:00+01:00' });
      await fixture.whenStable();
      expect(el.querySelector('[role="status"]')?.textContent).toContain('le stock a été augmenté');
      expect(el.querySelector('.actions')).toBeNull();
    });

    it('shows the server message when the change is refused', async () => {
      const { fixture, el, button } = await setup('ADMIN', 'BROUILLON');
      button!.click();
      http.expectOne('/api/purchases/3/send').flush({ message: "Impossible de passer l'achat de ENVOYEE à ENVOYEE." }, { status: 409, statusText: 'Conflict' });
      await fixture.whenStable();
      expect(el.querySelector('[role="alert"]')?.textContent).toContain("Impossible de passer l'achat");
    });

    it('registers the supplier invoice of a received purchase', async () => {
      const { fixture, el } = await setup('ADMIN', 'RECUE');
      const ref = el.querySelector<HTMLInputElement>('input[formControlName="supplierRef"]')!;
      ref.value = ' FV-2026-001 ';
      ref.dispatchEvent(new Event('input'));
      el.querySelector('form')!.dispatchEvent(new Event('submit'));

      const post = http.expectOne({ method: 'POST', url: '/api/purchases/3/supplier-invoice' });
      expect(post.request.body.supplierRef).toBe('FV-2026-001');
      expect(post.request.body.dueOn).toBeNull(); // vide : 60 jours par défaut côté serveur
      post.flush(INVOICE);
      await fixture.whenStable();
      expect(el.querySelector('.supplier-invoice')?.textContent).toContain('FV-2026-001');
      expect(el.querySelector('[role="status"]')?.textContent).toContain('à payer avant le 25/12/2026');
      expect(el.querySelector('input[formControlName="supplierRef"]')).toBeNull(); // le formulaire de facture disparaît…
      expect(el.querySelector('form.pay')).not.toBeNull(); // … et celui du paiement apparaît
    });

    it('asks for the supplier number before sending anything', async () => {
      const { fixture, el } = await setup('ADMIN', 'RECUE');
      el.querySelector('form')!.dispatchEvent(new Event('submit'));
      await fixture.whenStable();
      http.expectNone({ method: 'POST' });
      expect(el.querySelector('[role="alert"]')?.textContent).toContain('numéro de facture du fournisseur');
    });

    it('pays the supplier, proposing what is left by default', async () => {
      configure('ADMIN', PurchaseDetail);
      const fixture = TestBed.createComponent(PurchaseDetail);
      fixture.componentRef.setInput('id', 3);
      fixture.detectChanges();
      http.expectOne('/api/purchases/3').flush({ ...PURCHASE, status: 'RECUE', supplierInvoice: INVOICE });
      await fixture.whenStable();
      const el = fixture.nativeElement as HTMLElement;
      const amount = el.querySelector<HTMLInputElement>('form.pay input[formControlName="amount"]')!;
      expect(amount.value).toBe('1872.00'); // tout le reste par défaut
      amount.value = '1000.00';
      amount.dispatchEvent(new Event('input'));
      el.querySelector('form.pay')!.dispatchEvent(new Event('submit'));

      const post = http.expectOne({ method: 'POST', url: '/api/supplier-invoices/1/payments' });
      expect(post.request.body).toMatchObject({ amount: '1000.00', method: 'VIREMENT' });
      post.flush({
        ...INVOICE,
        paid: '1000.00',
        remaining: '872.00',
        status: 'PARTIELLE',
        payments: [{ id: 9, amount: '1000.00', paidOn: '2026-10-27', method: 'VIREMENT', reference: null }],
      });
      await fixture.whenStable();
      expect(el.querySelector('[role="status"]')?.textContent).toContain('il reste 872.00 à payer');
      expect(el.querySelector('table.supplier-payments tfoot')?.textContent).toContain('872.00');
      expect(el.querySelector<HTMLInputElement>('form.pay input[formControlName="amount"]')!.value).toBe('872.00');
    });

    it('records a supplier credit note for returned goods', async () => {
      configure('MAGASINIER', PurchaseDetail);
      const fixture = TestBed.createComponent(PurchaseDetail);
      fixture.componentRef.setInput('id', 3);
      fixture.detectChanges();
      http.expectOne('/api/purchases/3').flush({ ...PURCHASE, status: 'RECUE', supplierInvoice: INVOICE });
      await fixture.whenStable();
      const el = fixture.nativeElement as HTMLElement;
      const form = el.querySelector<HTMLFormElement>('form[aria-label="Avoir du fournisseur"]')!;
      const set = (name: string, value: string) => ((form.elements.namedItem(name) as HTMLInputElement).value = value);
      set('supplierRef', 'AV-2026-001');
      set('reason', 'Tôles rayées');
      set('qty-1', '2');
      form.dispatchEvent(new Event('submit'));

      const post = http.expectOne({ method: 'POST', url: '/api/supplier-invoices/1/credit-notes' });
      expect(post.request.body).toMatchObject({ supplierRef: 'AV-2026-001', reason: 'Tôles rayées', lines: [{ position: 1, quantity: '2' }] });
      post.flush({
        ...INVOICE,
        credited: '124.80',
        remaining: '1747.20',
        creditNotes: [{ id: 4, number: 'AVF-00004', supplierRef: 'AV-2026-001', issuedOn: '2026-10-27', reason: 'Tôles rayées', totalExclVat: '104.00', totalVat: '20.80', totalInclVat: '124.80' }],
        returnable: [{ ...INVOICE.returnable[0], returned: '2' }],
      });
      await fixture.whenStable();
      expect(el.querySelector('[role="status"]')?.textContent).toContain('Avoir enregistré : il reste 1747.20 à payer.');
      expect(el.querySelector('table.credit-notes')?.textContent).toContain('AV-2026-001');
      expect(el.querySelector('table.supplier-payments tfoot')?.textContent).toContain('124.80');
    });

    it('refuses a credit note without any returned quantity', async () => {
      configure('ADMIN', PurchaseDetail);
      const fixture = TestBed.createComponent(PurchaseDetail);
      fixture.componentRef.setInput('id', 3);
      fixture.detectChanges();
      http.expectOne('/api/purchases/3').flush({ ...PURCHASE, status: 'RECUE', supplierInvoice: INVOICE });
      await fixture.whenStable();
      const el = fixture.nativeElement as HTMLElement;
      el.querySelector('form[aria-label="Avoir du fournisseur"]')!.dispatchEvent(new Event('submit'));
      await fixture.whenStable();
      expect(el.querySelector('[role="alert"]')?.textContent).toContain('au moins une quantité retournée');
      http.expectNone('/api/supplier-invoices/1/credit-notes');
    });

    it('lets only the admin pay a supplier', async () => {
      configure('MAGASINIER', PurchaseDetail);
      const fixture = TestBed.createComponent(PurchaseDetail);
      fixture.componentRef.setInput('id', 3);
      fixture.detectChanges();
      http.expectOne('/api/purchases/3').flush({ ...PURCHASE, status: 'RECUE', supplierInvoice: INVOICE });
      await fixture.whenStable();
      const el = fixture.nativeElement as HTMLElement;
      expect(el.querySelector('table.supplier-payments')).not.toBeNull();
      expect(el.querySelector('form.pay')).toBeNull();
    });

    it('offers no invoice form before the purchase is received', async () => {
      const { el } = await setup('ADMIN', 'ENVOYEE');
      expect(el.querySelector('input[formControlName="supplierRef"]')).toBeNull();
    });

    it('lets a commercial read the purchase but not move it', async () => {
      const { el, button } = await setup('COMMERCIAL', 'ENVOYEE');
      expect(el.textContent).toContain('ACH-00003');
      expect(button).toBeNull();
    });
  });

  describe('SupplierInvoices', () => {
    it('lists supplier invoices by due date and flags the late ones', async () => {
      configure('COMMERCIAL', SupplierInvoices);
      const fixture = TestBed.createComponent(SupplierInvoices);
      http.expectOne('/api/supplier-invoices').flush({
        invoices: [
          { ...INVOICE, id: 2, supplierRef: 'FV-OLD', dueOn: '2026-09-01', overdue: true },
          INVOICE,
          { ...INVOICE, id: 3, supplierRef: 'FV-PAYEE', paid: '1872.00', remaining: '0.00', status: 'PAYEE' },
        ],
        totalToPay: '3744.00',
        overdueToPay: '1872.00',
      });
      await fixture.whenStable();
      const el = fixture.nativeElement as HTMLElement;
      expect(el.querySelector('.totals')?.textContent).toContain('Reste à payer : 3744.00');
      expect(el.querySelector('.totals')?.textContent).toContain('dont en retard : 1872.00');
      const rows = el.querySelectorAll('tbody tr');
      expect(rows.length).toBe(2); // la facture déjà payée est cachée par défaut
      expect(rows[0].textContent).toContain('(en retard)');
      expect(rows[1].textContent).toContain('FV-2026-001');
      expect(rows[1].querySelector('a')?.getAttribute('href')).toBe('/purchases/3');

      const box = el.querySelector<HTMLInputElement>('input[type="checkbox"]')!;
      box.checked = false;
      box.dispatchEvent(new Event('change'));
      await fixture.whenStable();
      expect(el.querySelectorAll('tbody tr').length).toBe(3);
    });
  });
});
