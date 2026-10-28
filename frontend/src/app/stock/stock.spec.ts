import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Role } from '../auth/auth.service';
import { signInAs } from '../testing';
import { Stock } from './stock';
import { StockLevel } from './stock.service';

const LEVELS: StockLevel[] = [
  { productId: 1, reference: 'EX-TOLE-01', name: 'Tôle', unit: 'M2', available: '15', toDeliver: '0', forecast: '15', minStock: '20', alert: 'BAS', avgCost: '50.4390', value: '756.59' },
  { productId: 2, reference: 'EX-VIS-01', name: 'Vis', unit: 'PIECE', available: '400', toDeliver: '0', forecast: '400', minStock: '0', alert: null, avgCost: '0.1800', value: '72.00' },
  { productId: 3, reference: 'EX-NEUF', name: 'Neuf', unit: 'PIECE', available: '0', toDeliver: '0', forecast: '0', minStock: '0', alert: 'RUPTURE', avgCost: '0.0000', value: '0.00' },
];

describe('Stock', () => {
  let http: HttpTestingController;

  afterEach(() => sessionStorage.clear());

  async function setup(role: Role) {
    signInAs(role);
    TestBed.configureTestingModule({
      imports: [Stock],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Stock);
    const el = fixture.nativeElement as HTMLElement;
    http.expectOne('/api/stock').flush(LEVELS);
    await fixture.whenStable();
    const button = (label: string) => [...el.querySelectorAll('button')].find((b) => b.textContent?.trim() === label);
    const rows = () => [...el.querySelectorAll('table:first-of-type tbody tr')].map((r) => r.textContent ?? '');
    return { fixture, el, button, rows };
  }

  function type(el: HTMLElement, selector: string, value: string) {
    const input = el.querySelector<HTMLInputElement>(selector)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
  }

  it('shows levels, alerts and can filter them', async () => {
    const { fixture, el, rows } = await setup('MAGASINIER');
    expect(el.textContent).toContain('2 produit(s) à surveiller');
    expect(rows()[0]).toContain('À recommander');
    expect(rows()[0]).toContain('50.4390');
    expect(rows()[0]).toContain('756.59');
    expect(rows()[2]).toContain('Rupture');

    const filter = el.querySelector<HTMLInputElement>('input[type="checkbox"]')!;
    filter.checked = true;
    filter.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    expect(rows().length).toBe(2);
    expect(rows().join()).not.toContain('EX-VIS-01');
  });

  it('opens the history of a product', async () => {
    const { fixture, el, button } = await setup('MAGASINIER');
    [...el.querySelectorAll('tbody button')][0].dispatchEvent(new Event('click'));
    http.expectOne('/api/stock/1/moves').flush([
      { id: 2, productId: 1, type: 'OUT', quantity: '35', reason: 'Commande CMD-00038', createdAt: '2026-10-25T14:00:00+01:00', unitCost: null },
      { id: 1, productId: 1, type: 'IN', quantity: '50', reason: 'Réception', createdAt: '2026-10-25T13:00:00+01:00', unitCost: '52.0000' },
    ]);
    await fixture.whenStable();
    const panel = el.querySelector('section.panel')!;
    expect(panel.textContent).toContain('−35');
    expect(panel.textContent).toContain('Commande CMD-00038');
    expect(panel.textContent).toContain('52.0000'); // coût figé de l'entrée
    expect(panel.textContent).toContain('—'); // sortie ancienne : coût inconnu
    expect(button('Enregistrer le seuil')).toBeTruthy();
  });

  it('records a move and reloads the stock', async () => {
    const { fixture, el } = await setup('MAGASINIER');
    const select = el.querySelector<HTMLSelectElement>('select[formControlName="productId"]')!;
    select.selectedIndex = 2;
    select.dispatchEvent(new Event('change'));
    el.querySelector<HTMLInputElement>('input[value="OUT"]')!.click();
    type(el, 'input[formControlName="quantity"]', '5');
    type(el, 'input[formControlName="reason"]', 'Casse');
    el.querySelectorAll('form')[0].dispatchEvent(new Event('submit'));

    const post = http.expectOne({ method: 'POST', url: '/api/stock/moves' });
    expect(post.request.body).toEqual({ productId: 2, type: 'OUT', quantity: '5', reason: 'Casse' });
    post.flush({});
    http.expectOne('/api/stock').flush(LEVELS);
    await fixture.whenStable();
    expect(el.querySelector('[role="status"]')?.textContent).toContain('Sortie enregistrée.');
  });

  it('shows why the server refuses a move', async () => {
    const { fixture, el } = await setup('MAGASINIER');
    const select = el.querySelector<HTMLSelectElement>('select[formControlName="productId"]')!;
    select.selectedIndex = 1;
    select.dispatchEvent(new Event('change'));
    type(el, 'input[formControlName="quantity"]', '99');
    type(el, 'input[formControlName="reason"]', 'Test');
    el.querySelectorAll('form')[0].dispatchEvent(new Event('submit'));
    http
      .expectOne('/api/stock/moves')
      .flush({ message: 'Stock insuffisant pour EX-TOLE-01 : 15 disponible(s), 99 demandé(s).' }, { status: 409, statusText: 'Conflict' });
    await fixture.whenStable();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('Stock insuffisant');
  });

  it('saves a new alert threshold', async () => {
    const { fixture, el, button } = await setup('ADMIN');
    [...el.querySelectorAll('tbody button')][1].dispatchEvent(new Event('click'));
    http.expectOne('/api/stock/2/moves').flush([]);
    await fixture.whenStable();
    type(el, 'input[formControlName="minStock"]', '50');
    button('Enregistrer le seuil')!.click();
    const put = http.expectOne({ method: 'PUT', url: '/api/stock/2/min-stock' });
    expect(put.request.body).toEqual({ minStock: '50' });
    put.flush(LEVELS[1]);
    http.expectOne('/api/stock').flush(LEVELS);
  });

  it('lets a commercial look but not move stock', async () => {
    const { el } = await setup('COMMERCIAL');
    expect(el.querySelector('form')).toBeNull();
    expect(el.querySelector('tbody')?.textContent).toContain('EX-TOLE-01');
  });

  it('shows what is promised to clients and what is really free', async () => {
    signInAs('MAGASINIER');
    TestBed.configureTestingModule({ imports: [Stock], providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Stock);
    http.expectOne('/api/stock').flush([
      { productId: 7, reference: 'EX-PROMIS', name: 'Promis', unit: 'PIECE', available: '10', toDeliver: '11', forecast: '-1', minStock: '0', alert: 'RUPTURE', avgCost: '1.0000', value: '10.00' },
    ]);
    await fixture.whenStable();
    const row = (fixture.nativeElement as HTMLElement).querySelector('tbody tr')!;
    const cells = [...row.querySelectorAll('td')].map((c) => c.textContent?.trim());
    expect(cells.slice(2, 5)).toEqual(['10', '11', '-1']); // en stock, à livrer, prévu
    expect(row.querySelectorAll('td')[4].classList).toContain('warn');
  });
});
