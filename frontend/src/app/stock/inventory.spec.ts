import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { signInAs } from '../testing';
import { InventoryPage } from './inventory';
import { Inventory, StockLevel } from './stock.service';

const LEVELS: StockLevel[] = [
  { productId: 1, reference: 'EX-VIS-01', name: 'Vis', unit: 'PIECE', available: '10', toDeliver: '0', forecast: '10', minStock: '0', alert: null, avgCost: '2.5000', value: '25.00' },
  { productId: 2, reference: 'EX-ECROU-01', name: 'Écrou', unit: 'PIECE', available: '0', toDeliver: '0', forecast: '0', minStock: '0', alert: 'RUPTURE', avgCost: '1.0000', value: '0.00' },
  { productId: 3, reference: 'EX-TOLE-01', name: 'Tôle', unit: 'M2', available: '15', toDeliver: '0', forecast: '15', minStock: '0', alert: null, avgCost: '50.0000', value: '750.00' },
];

const DONE: Inventory = {
  id: 7,
  number: 'INV-00007',
  countedOn: '2026-10-29',
  lines: [
    { productId: 1, reference: 'EX-VIS-01', name: 'Vis', unit: 'PIECE', expected: '10', counted: '7', difference: '-3', unitCost: '2.5000', differenceValue: '-7.50' },
    { productId: 2, reference: 'EX-ECROU-01', name: 'Écrou', unit: 'PIECE', expected: '0', counted: '4', difference: '4', unitCost: '1.0000', differenceValue: '4.00' },
  ],
  totalDifferenceValue: '-3.50',
};

describe('InventoryPage', () => {
  let http: HttpTestingController;

  afterEach(() => sessionStorage.clear());

  async function setup(history: Inventory[] = []) {
    signInAs('MAGASINIER');
    TestBed.configureTestingModule({ imports: [InventoryPage], providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(InventoryPage);
    const el = fixture.nativeElement as HTMLElement;
    http.expectOne('/api/stock').flush(LEVELS);
    http.expectOne('/api/stock/inventories').flush(history);
    await fixture.whenStable();
    const type = (reference: string, value: string) => {
      const input = el.querySelector<HTMLInputElement>(`input[aria-label="Quantité comptée ${reference}"]`)!;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    };
    const submit = () => el.querySelector('form')!.dispatchEvent(new Event('submit'));
    return { fixture, el, type, submit };
  }

  it('sends only the counted products, then shows the sheet with its differences', async () => {
    const { fixture, el, type, submit } = await setup();
    type('EX-VIS-01', '7');
    type('EX-ECROU-01', ' 4 ');
    await fixture.whenStable();
    expect(el.querySelector('button[type="submit"]')?.textContent).toContain('2 produit(s)');

    submit();
    const req = http.expectOne({ method: 'POST', url: '/api/stock/inventories' });
    expect(req.request.body).toEqual({ lines: [{ productId: 1, counted: '7' }, { productId: 2, counted: '4' }] }); // la tôle n'est pas comptée
    req.flush(DONE);
    http.expectOne('/api/stock').flush(LEVELS);
    http.expectOne('/api/stock/inventories').flush([DONE]);
    await fixture.whenStable();

    expect(el.querySelector('[role="status"]')?.textContent).toContain('Inventaire INV-00007 validé : 2 produit(s)');
    const rows = [...el.querySelectorAll('table.sheet tbody tr')].map((r) => r.textContent ?? '');
    expect(rows[0]).toMatch(/-3.*-7\.50/);
    expect(rows[1]).toMatch(/\+4.*\+4\.00/);
    expect(el.querySelector('table.sheet tfoot')?.textContent).toContain('-3.50');
    expect(el.querySelector('table.history tbody')?.textContent).toContain('INV-00007');
    expect(el.querySelector<HTMLInputElement>('input[aria-label="Quantité comptée EX-VIS-01"]')!.value).toBe(''); // feuille vidée
  });

  it('refuses an empty sheet or a wrong quantity without calling the server', async () => {
    const { fixture, el, type, submit } = await setup();
    submit();
    await fixture.whenStable();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('au moins une quantité');

    type('EX-VIS-01', '-2');
    submit();
    await fixture.whenStable();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('Quantité invalide');
    expect(el.querySelector('input[aria-label="Quantité comptée EX-VIS-01"]')?.getAttribute('aria-invalid')).toBe('true');
    http.expectNone('/api/stock/inventories');
  });

  it('shows the server message when the inventory is refused', async () => {
    const { fixture, el, type, submit } = await setup();
    type('EX-VIS-01', '7');
    submit();
    http
      .expectOne({ method: 'POST', url: '/api/stock/inventories' })
      .flush({ message: "Un produit ne se compte qu'une fois par inventaire." }, { status: 409, statusText: 'Conflict' });
    await fixture.whenStable();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain("qu'une fois");
  });

  it('opens a past sheet from the history', async () => {
    const { fixture, el } = await setup([DONE]);
    [...el.querySelectorAll<HTMLButtonElement>('table.history button')][0].click();
    await fixture.whenStable();
    expect(el.querySelector('h3')?.textContent).toContain('Feuille INV-00007 du 29/10/2026');
  });
});
