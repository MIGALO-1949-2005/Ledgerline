import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Products } from './products';
import { signInAs } from '../testing';

const SAMPLE = {
  id: 1,
  reference: 'EX-01',
  name: 'Produit exemple',
  unit: 'M2',
  unitPrice: '85.00',
  vatRate: '20.00',
};

describe('Products', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    signInAs('MAGASINIER');
    TestBed.configureTestingModule({
      imports: [Products],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => sessionStorage.clear());

  function setup() {
    const fixture = TestBed.createComponent(Products);
    const el = fixture.nativeElement as HTMLElement;
    return { fixture, el };
  }

  function fill(el: HTMLElement, name: string, value: string) {
    const input = el.querySelector<HTMLInputElement>(`[formControlName="${name}"]`)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
  }

  it('shows grey lines while loading, then says the list is empty only once it knows', async () => {
    const { fixture, el } = setup();
    await fixture.whenStable();
    expect(el.querySelector('tbody app-skeleton')?.getAttribute('role')).toBe('status');
    expect(el.querySelector('tbody')?.textContent).toContain('Chargement…'); // lu par un lecteur d'écran
    expect(el.querySelector('tbody app-empty')).toBeNull(); // pas de faux « Aucun produit »

    http.expectOne('/api/products').flush([]);
    await fixture.whenStable();
    expect(el.querySelector('tbody app-skeleton')).toBeNull();
    expect(el.querySelector('tbody app-empty')?.textContent).toContain("Aucun produit pour l'instant");
  });

  it('lists products with the amount kept as text', async () => {
    const { fixture, el } = setup();
    http.expectOne('/api/products').flush([SAMPLE]);
    await fixture.whenStable();
    expect(el.querySelector('tbody')?.textContent).toContain('85.00');
  });

  it('posts the form then reloads the list', async () => {
    const { fixture, el } = setup();
    http.expectOne('/api/products').flush([]);
    await fixture.whenStable();

    fill(el, 'reference', 'EX-01');
    fill(el, 'name', 'Produit exemple');
    fill(el, 'unitPrice', '85.00');
    el.querySelector('form')!.dispatchEvent(new Event('submit'));

    const post = http.expectOne({ method: 'POST', url: '/api/products' });
    expect(post.request.body).toEqual({
      reference: 'EX-01',
      name: 'Produit exemple',
      unit: 'PIECE',
      unitPrice: '85.00',
      vatRate: '20',
    });
    post.flush(SAMPLE);
    http.expectOne('/api/products').flush([SAMPLE]);
    await fixture.whenStable();
    expect(el.querySelector('tbody')?.textContent).toContain('EX-01');
  });

  it('shows an error when the server refuses', async () => {
    const { fixture, el } = setup();
    http.expectOne('/api/products').flush([]);
    await fixture.whenStable();

    fill(el, 'reference', 'EX-01');
    fill(el, 'name', 'Produit exemple');
    fill(el, 'unitPrice', '85.00');
    el.querySelector('form')!.dispatchEvent(new Event('submit'));
    http.expectOne({ method: 'POST', url: '/api/products' }).flush(null, { status: 400, statusText: 'Bad Request' });
    await fixture.whenStable();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('Produit refusé');
  });

  it('hides the add form from a commercial', async () => {
    sessionStorage.clear();
    signInAs('COMMERCIAL');
    const { fixture, el } = setup();
    http.expectOne('/api/products').flush([]);
    await fixture.whenStable();
    expect(el.querySelector('form')).toBeNull();
  });

  it('offers only the five Moroccan VAT rates, 20 % by default', async () => {
    const { fixture, el } = setup();
    http.expectOne('/api/products').flush([]);
    await fixture.whenStable();

    const select = el.querySelector<HTMLSelectElement>('select[formControlName="vatRate"]')!;
    expect([...select.options].map((o) => o.value)).toEqual(['20', '14', '10', '7', '0']);
    expect(select.value).toBe('20');
  });
});
