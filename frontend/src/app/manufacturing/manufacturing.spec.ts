import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Role } from '../auth/auth.service';
import { signInAs } from '../testing';
import { Manufacturing } from './manufacturing';
import { ManufacturingOrder } from './manufacturing.service';

const PRODUCTS = [
  { id: 1, reference: 'EX-PANNEAU-01', name: 'Panneau', unit: 'PIECE' },
  { id: 2, reference: 'EX-TOLE-01', name: 'Tôle', unit: 'M2' },
  { id: 3, reference: 'EX-VIS-01', name: 'Vis', unit: 'PIECE' },
];

const PLANNED: ManufacturingOrder = {
  id: 3,
  number: 'FAB-00003',
  productId: 1,
  reference: 'EX-PANNEAU-01',
  name: 'Panneau',
  unit: 'PIECE',
  quantity: '20',
  status: 'PLANIFIE',
  createdAt: '2026-10-25T16:00:00+01:00',
  completedAt: null,
  components: [
    { componentId: 2, reference: 'EX-TOLE-01', name: 'Tôle', unit: 'M2', quantity: '10' },
    { componentId: 3, reference: 'EX-VIS-01', name: 'Vis', unit: 'PIECE', quantity: '160' },
  ],
};

describe('Fabrication', () => {
  let http: HttpTestingController;

  afterEach(() => sessionStorage.clear());

  async function setup(role: Role) {
    signInAs(role);
    TestBed.configureTestingModule({
      imports: [Manufacturing],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Manufacturing);
    const el = fixture.nativeElement as HTMLElement;
    http.expectOne('/api/products').flush(PRODUCTS);
    http.expectOne('/api/manufacturing').flush([PLANNED]);
    await fixture.whenStable();
    const button = (text: string) => [...el.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith(text));
    return { fixture, el, button };
  }

  function choose(select: HTMLSelectElement, index: number) {
    select.selectedIndex = index;
    select.dispatchEvent(new Event('change'));
  }

  async function openPanelBom(fixture: { whenStable(): Promise<unknown> }, el: HTMLElement) {
    choose(el.querySelector('section select')!, 1);
    http.expectOne('/api/products/1/bom').flush({
      productId: 1,
      reference: 'EX-PANNEAU-01',
      name: 'Panneau',
      lines: [{ componentId: 2, reference: 'EX-TOLE-01', name: 'Tôle', unit: 'M2', quantity: '0.5' }],
    });
    await fixture.whenStable();
  }

  it('shows what a product is made of', async () => {
    const { fixture, el } = await setup('COMMERCIAL');
    await openPanelBom(fixture, el);
    expect(el.querySelector('caption')?.textContent).toContain('1 EX-PANNEAU-01');
    expect(el.querySelector('section tbody')?.textContent).toContain('0.5');
    expect(el.querySelector('form')).toBeNull(); // le commercial ne peut rien modifier
  });

  it('edits the bill of materials without offering the product as its own component', async () => {
    const { fixture, el, button } = await setup('MAGASINIER');
    await openPanelBom(fixture, el);
    button('Modifier la nomenclature')!.click();
    await fixture.whenStable();

    const options = [...el.querySelectorAll('select[formControlName="componentId"] option')].map((o) => o.textContent);
    expect(options.join()).not.toContain('EX-PANNEAU-01');

    button('+ Ajouter')!.click();
    await fixture.whenStable();
    const selects = el.querySelectorAll<HTMLSelectElement>('select[formControlName="componentId"]');
    choose(selects[1], 2);
    const qty = el.querySelectorAll<HTMLInputElement>('input[formControlName="quantity"]')[1];
    qty.value = '8';
    qty.dispatchEvent(new Event('input'));
    button('Enregistrer la nomenclature')!.click();

    const put = http.expectOne({ method: 'PUT', url: '/api/products/1/bom' });
    expect(put.request.body).toEqual({ lines: [{ componentId: 2, quantity: '0.5' }, { componentId: 3, quantity: '8' }] });
    put.flush({ productId: 1, reference: 'EX-PANNEAU-01', name: 'Panneau', lines: [] });
    await fixture.whenStable();
    expect(el.querySelector('[role="status"]')?.textContent).toContain('Nomenclature de EX-PANNEAU-01 enregistrée');
  });

  it('shows the loop error sent by the server', async () => {
    const { fixture, el, button } = await setup('MAGASINIER');
    await openPanelBom(fixture, el);
    button('Modifier la nomenclature')!.click();
    await fixture.whenStable();
    button('Enregistrer la nomenclature')!.click();
    http
      .expectOne('/api/products/1/bom')
      .flush({ message: 'Boucle impossible : EX-PANNEAU-01 ne peut pas entrer dans sa propre fabrication.' }, { status: 409, statusText: 'Conflict' });
    await fixture.whenStable();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('Boucle impossible');
  });

  it('lists orders with their needs and completes a planned one', async () => {
    const { fixture, el, button } = await setup('MAGASINIER');
    expect(el.textContent?.replace(/\s+/g, ' ')).toContain('10 EX-TOLE-01, 160 EX-VIS-01');
    button('Terminer')!.click();
    http.expectOne({ method: 'POST', url: '/api/manufacturing/3/complete' }).flush({ ...PLANNED, status: 'TERMINE' });
    http.expectOne('/api/manufacturing').flush([{ ...PLANNED, status: 'TERMINE', completedAt: '2026-10-25T17:00:00+01:00' }]);
    await fixture.whenStable();
    expect(el.querySelector('[role="status"]')?.textContent).toContain('FAB-00003 terminé');
    expect(button('Terminer')).toBeUndefined();
  });

  it('shows which component is missing', async () => {
    const { fixture, el, button } = await setup('ADMIN');
    button('Terminer')!.click();
    http
      .expectOne('/api/manufacturing/3/complete')
      .flush({ message: 'Stock insuffisant pour EX-VIS-01 : 100 disponible(s), 160 demandé(s).' }, { status: 409, statusText: 'Conflict' });
    await fixture.whenStable();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('Stock insuffisant pour EX-VIS-01');
  });

  it('plans a new order', async () => {
    const { fixture, el } = await setup('MAGASINIER');
    const planForm = el.querySelectorAll('form')[0];
    choose(planForm.querySelector('select')!, 1);
    const qty = planForm.querySelector<HTMLInputElement>('input')!;
    qty.value = '5';
    qty.dispatchEvent(new Event('input'));
    planForm.dispatchEvent(new Event('submit'));
    const post = http.expectOne({ method: 'POST', url: '/api/manufacturing' });
    expect(post.request.body).toEqual({ productId: 1, quantity: '5' });
    post.flush({ ...PLANNED, id: 4, number: 'FAB-00004' });
    http.expectOne('/api/manufacturing').flush([]);
    await fixture.whenStable();
    expect(el.querySelector('[role="status"]')?.textContent).toContain('FAB-00004 planifié');
  });
});
