import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { signInAs } from '../testing';
import { Orders } from './orders';
import { QuoteDetail } from './quote-detail';
import { Quotes } from './quotes';
import { Quote } from './sales.service';

const QUOTE: Quote = {
  id: 5,
  number: 'DEV-00005',
  partnerId: 1,
  partnerName: 'Client Exemple Alpha',
  status: 'BROUILLON',
  createdAt: '2026-10-25T10:00:00+01:00',
  lines: [
    {
      position: 1,
      productId: 1,
      reference: 'EX-01',
      name: 'Produit exemple',
      unit: 'M2',
      quantity: '12.5',
      unitPrice: '85.00',
      vatRate: '20.00',
      totalExclVat: '1062.50',
    },
  ],
  totalExclVat: '1062.50',
  totalVat: '212.50',
  totalInclVat: '1275.00',
  orderNumber: null,
};

describe('Ventes', () => {
  let http: HttpTestingController;

  function configure(...imports: unknown[]) {
    TestBed.configureTestingModule({
      imports: imports as never[],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
  }

  afterEach(() => sessionStorage.clear());

  describe('Quotes', () => {
    async function setup() {
      configure(Quotes);
      const fixture = TestBed.createComponent(Quotes);
      const el = fixture.nativeElement as HTMLElement;
      http.expectOne('/api/quotes').flush([QUOTE]);
      await fixture.whenStable(); // le formulaire (composant enfant) apparaît, puis charge clients et produits
      http.expectOne('/api/partners').flush([
        { id: 1, type: 'CLIENT', name: 'Client Exemple Alpha' },
        { id: 2, type: 'SUPPLIER', name: 'Fournisseur Exemple Beta' },
      ]);
      http.expectOne('/api/products').flush([{ id: 1, reference: 'EX-01', name: 'Produit', unit: 'M2', unitPrice: '85.00' }]);
      await fixture.whenStable();
      return { fixture, el };
    }

    function choose(select: HTMLSelectElement, index: number) {
      select.selectedIndex = index;
      select.dispatchEvent(new Event('change'));
    }

    it('lists quotes and offers only clients', async () => {
      signInAs('COMMERCIAL');
      const { el } = await setup();
      expect(el.querySelector('tbody')?.textContent).toContain('DEV-00005');
      const clients = [...el.querySelectorAll('select[formControlName="partnerId"] option')].map((o) => o.textContent);
      expect(clients).toContain('Client Exemple Alpha');
      expect(clients).not.toContain('Fournisseur Exemple Beta');
    });

    it('creates a quote with several lines then opens it', async () => {
      signInAs('COMMERCIAL');
      const { fixture, el } = await setup();
      const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);

      choose(el.querySelector('select[formControlName="partnerId"]')!, 1);
      [...el.querySelectorAll('button')].find((b) => b.textContent?.includes('Ajouter une ligne'))!.click();
      await fixture.whenStable();
      const products = el.querySelectorAll<HTMLSelectElement>('select[formControlName="productId"]');
      choose(products[0], 1);
      choose(products[1], 1);
      const qty = el.querySelectorAll<HTMLInputElement>('input[formControlName="quantity"]')[1];
      qty.value = '2.5';
      qty.dispatchEvent(new Event('input'));
      el.querySelector('form')!.dispatchEvent(new Event('submit'));

      const post = http.expectOne({ method: 'POST', url: '/api/quotes' });
      expect(post.request.body).toEqual({
        partnerId: 1,
        lines: [
          { productId: 1, quantity: '1' },
          { productId: 1, quantity: '2.5' },
        ],
      });
      post.flush(QUOTE);
      expect(navigate).toHaveBeenCalledWith(['/quotes', 5]);
    });

    it('refuses a quote without client or product', async () => {
      signInAs('COMMERCIAL');
      const { fixture, el } = await setup();
      el.querySelector('form')!.dispatchEvent(new Event('submit'));
      await fixture.whenStable();
      http.expectNone({ method: 'POST' });
      expect(el.querySelector('[role="alert"]')?.textContent).toContain('Choisis un client');
    });

    it('shows no form to a magasinier', async () => {
      signInAs('MAGASINIER');
      configure(Quotes);
      const fixture = TestBed.createComponent(Quotes);
      http.expectOne('/api/quotes').flush([]);
      http.expectNone('/api/partners');
      await fixture.whenStable();
      expect((fixture.nativeElement as HTMLElement).querySelector('form')).toBeNull();
    });
  });

  describe('QuoteDetail', () => {
    async function setup(status: Quote['status']) {
      configure(QuoteDetail);
      const fixture = TestBed.createComponent(QuoteDetail);
      fixture.componentRef.setInput('id', 5);
      fixture.detectChanges();
      http.expectOne('/api/quotes/5').flush({ ...QUOTE, status });
      await fixture.whenStable();
      const el = fixture.nativeElement as HTMLElement;
      const button = (label: string) => [...el.querySelectorAll('button')].find((b) => b.textContent?.includes(label));
      return { fixture, el, button };
    }

    it('shows lines, totals and the next step', async () => {
      signInAs('COMMERCIAL');
      const { el, button } = await setup('BROUILLON');
      expect(el.querySelector('tfoot')?.textContent).toContain('1275.00');
      expect(el.querySelector('[aria-current="step"]')?.textContent).toBe('Brouillon');
      expect(button('Marquer comme envoyé')).toBeTruthy();
    });

    it('moves the quote to the next state', async () => {
      signInAs('COMMERCIAL');
      const { fixture, el, button } = await setup('ACCEPTE');
      button('Transformer en commande')!.click();
      http.expectOne({ method: 'POST', url: '/api/quotes/5/order' }).flush({ ...QUOTE, status: 'COMMANDE', orderNumber: 'CMD-00001' });
      await fixture.whenStable();
      expect(el.textContent).toContain('CMD-00001');
      expect(button('Transformer')).toBeUndefined();
    });

    it('shows the server message when the change is refused', async () => {
      signInAs('COMMERCIAL');
      const { fixture, el, button } = await setup('BROUILLON');
      button('Marquer comme envoyé')!.click();
      http
        .expectOne('/api/quotes/5/send')
        .flush({ message: 'Impossible de passer le devis de ENVOYE à ENVOYE.' }, { status: 409, statusText: 'Conflict' });
      await fixture.whenStable();
      expect(el.querySelector('[role="alert"]')?.textContent).toContain('Impossible de passer le devis');
    });

    it('rewrites a draft quote with the shared form', async () => {
      signInAs('COMMERCIAL');
      const { fixture, el, button } = await setup('BROUILLON');
      button('Modifier')!.click();
      await fixture.whenStable();
      http.expectOne('/api/partners').flush([{ id: 1, type: 'CLIENT', name: 'Client Exemple Alpha' }]);
      http.expectOne('/api/products').flush([{ id: 1, reference: 'EX-01', name: 'Produit', unit: 'M2', unitPrice: '85.00' }]);
      await fixture.whenStable();

      const qty = el.querySelector<HTMLInputElement>('input[formControlName="quantity"]')!;
      expect(qty.value).toBe('12.5'); // prérempli avec la ligne existante
      qty.value = '10';
      qty.dispatchEvent(new Event('input'));
      el.querySelector('app-quote-form form')!.dispatchEvent(new Event('submit'));

      const put = http.expectOne({ method: 'PUT', url: '/api/quotes/5' });
      expect(put.request.body).toEqual({ partnerId: 1, lines: [{ productId: 1, quantity: '10' }] });
      put.flush({ ...QUOTE, totalInclVat: '1020.00' });
      await fixture.whenStable();
      expect(el.querySelector('app-quote-form')).toBeNull();
      expect(el.querySelector('[role="status"]')?.textContent).toContain('Devis modifié');
    });

    it('does not offer to edit a quote already sent', async () => {
      signInAs('COMMERCIAL');
      const { button } = await setup('ENVOYE');
      expect(button('Modifier')).toBeUndefined();
    });

    it('lets a magasinier read the quote but not change it', async () => {
      signInAs('MAGASINIER');
      const { button } = await setup('BROUILLON');
      expect(button('Marquer')).toBeUndefined();
      expect(button('Télécharger le PDF')).toBeTruthy();
    });
  });

  it('lists orders with their margin and delivery', async () => {
    signInAs('MAGASINIER');
    configure(Orders);
    const fixture = TestBed.createComponent(Orders);
    http.expectOne('/api/orders').flush([
      {
        id: 1,
        number: 'CMD-00001',
        quoteId: 5,
        quoteNumber: 'DEV-00005',
        partnerName: 'Client Exemple Alpha',
        createdAt: '2026-10-25T10:00:00+01:00',
        totalInclVat: '1275.00',
        totalExclVat: '1062.50',
        costOfGoods: '504.39',
        margin: '558.11',
        marginRate: '52.5',
        invoices: [],
        delivery: 'PARTIELLE',
        stockAtDelivery: false,
      },
      {
        id: 2,
        number: 'CMD-00002',
        quoteId: 4,
        quoteNumber: 'DEV-00004',
        partnerName: 'Client Exemple Alpha',
        createdAt: '2026-10-01T10:00:00+01:00',
        totalInclVat: '120.00',
        totalExclVat: '100.00',
        costOfGoods: null,
        margin: null,
        marginRate: null,
        invoices: [{ id: 7, number: 'FAC-00007' }],
        delivery: 'AUCUNE',
        stockAtDelivery: false,
      },
      {
        id: 3,
        number: 'CMD-00003',
        quoteId: 6,
        quoteNumber: 'DEV-00006',
        partnerName: 'Client Exemple Delta',
        createdAt: '2026-10-27T10:00:00+01:00',
        totalInclVat: '120.00',
        totalExclVat: '100.00',
        costOfGoods: null,
        margin: null,
        marginRate: null,
        invoices: [],
        delivery: 'PARTIELLE',
        stockAtDelivery: true,
      },
    ]);
    await fixture.whenStable();
    const rows = (fixture.nativeElement as HTMLElement).querySelectorAll('tbody tr');
    expect(rows[0].textContent).toContain('558.11');
    expect(rows[0].textContent).toContain('(52.5 %)');
    expect(rows[1].textContent).toContain('coût inconnu'); // commande d'avant les coûts
    expect(rows[2].textContent).toContain('connue à la livraison'); // pas encore tout livré
    expect(rows[0].textContent).toContain('Livrée en partie');
    expect(rows[1].textContent).toContain('FAC-00007');
    // Le magasinier ne voit ni les devis ni les factures : leurs numéros sont du texte, pas des liens.
    expect(rows[0].textContent).toContain('DEV-00005');
    expect([...rows[0].querySelectorAll('a')].map((a) => a.textContent)).toEqual(['Livraisons']);
    expect(rows[1].querySelector('a[href="/invoices/7"]')).toBeNull();
  });

  it('gives the commercial links to the quote and the invoice', async () => {
    signInAs('COMMERCIAL');
    configure(Orders);
    const fixture = TestBed.createComponent(Orders);
    http.expectOne('/api/orders').flush([
      {
        id: 2,
        number: 'CMD-00002',
        quoteId: 4,
        quoteNumber: 'DEV-00004',
        partnerName: 'Client Exemple Alpha',
        createdAt: '2026-10-01T10:00:00+01:00',
        totalInclVat: '120.00',
        totalExclVat: '100.00',
        costOfGoods: null,
        margin: null,
        marginRate: null,
        invoices: [{ id: 7, number: 'FAC-00007' }],
        delivery: 'AUCUNE',
        stockAtDelivery: false,
      },
    ]);
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('a[href="/quotes/4"]')?.textContent).toBe('DEV-00004');
    expect(el.querySelector('a[href="/invoices/7"]')?.textContent).toBe('FAC-00007');
  });
});
