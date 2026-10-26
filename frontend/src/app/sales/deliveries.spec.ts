import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Role } from '../auth/auth.service';
import { signInAs } from '../testing';
import { DeliveriesPage } from './deliveries';
import { Deliveries } from './sales.service';

// Commande : 10 tôles (6 déjà livrées) et 4 vis (aucune livrée).
const DATA: Deliveries = {
  orderId: 38,
  orderNumber: 'CMD-00038',
  partnerName: 'Client Exemple Gamma',
  lines: [
    { quoteLineId: 1, reference: 'EX-TOLE-01', name: 'Tôle', unit: 'M2', ordered: '10', delivered: '6', remaining: '4' },
    { quoteLineId: 2, reference: 'EX-VIS-01', name: 'Vis', unit: 'PIECE', ordered: '4', delivered: '0', remaining: '4' },
  ],
  notes: [
    {
      id: 5,
      number: 'BL-00005',
      deliveredOn: '2026-10-26',
      invoiceId: 140,
      invoiceNumber: 'FAC-00140',
      lines: [{ reference: 'EX-TOLE-01', name: 'Tôle', unit: 'M2', quantity: '6' }],
    },
  ],
  state: 'PARTIELLE',
};

describe('DeliveriesPage', () => {
  let http: HttpTestingController;

  afterEach(() => sessionStorage.clear());

  async function setup(role: Role) {
    signInAs(role);
    TestBed.configureTestingModule({
      imports: [DeliveriesPage],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(DeliveriesPage);
    (fixture.componentRef as ComponentRef<DeliveriesPage>).setInput('id', 38);
    fixture.detectChanges();
    http.expectOne('/api/orders/38/deliveries').flush(DATA);
    await fixture.whenStable();
    return { fixture, el: fixture.nativeElement as HTMLElement };
  }

  const quantity = (el: HTMLElement, ref: string) =>
    el.querySelector<HTMLInputElement>(`input[aria-label="Quantité à livrer pour ${ref}"]`)!;

  it('shows what is left to deliver and the existing delivery notes', async () => {
    const { el } = await setup('MAGASINIER');
    const rows = el.querySelectorAll('table.order-lines tbody tr');
    expect(rows[0].textContent).toContain('10');
    expect(quantity(el, 'EX-TOLE-01').value).toBe('4'); // par défaut : tout le reste
    expect(el.querySelector('table.notes')?.textContent).toContain('FAC-00140');
  });

  it('delivers only the lines with a quantity', async () => {
    const { fixture, el } = await setup('MAGASINIER');
    const screws = quantity(el, 'EX-VIS-01');
    screws.value = '0';
    screws.dispatchEvent(new Event('input'));
    [...el.querySelectorAll('button')].find((b) => b.textContent?.includes('Créer le bon'))!.click();

    const post = http.expectOne({ method: 'POST', url: '/api/orders/38/deliveries' });
    expect(post.request.body).toEqual({ lines: [{ quoteLineId: 1, quantity: '4' }] });
    post.flush({
      ...DATA,
      lines: [{ ...DATA.lines[0], delivered: '10', remaining: '0' }, DATA.lines[1]],
      notes: [...DATA.notes, { id: 6, number: 'BL-00006', deliveredOn: '2026-10-26', invoiceId: null, invoiceNumber: null, lines: [] }],
    });
    await fixture.whenStable();
    expect(el.querySelector('[role="status"]')?.textContent).toContain('BL-00006 créé');
    expect(el.querySelector('table.notes')?.textContent).toContain('À facturer');
  });

  it('refuses more than what is left, before asking the server', async () => {
    const { fixture, el } = await setup('MAGASINIER');
    const sheets = quantity(el, 'EX-TOLE-01');
    sheets.value = '5';
    sheets.dispatchEvent(new Event('input'));
    [...el.querySelectorAll('button')].find((b) => b.textContent?.includes('Créer le bon'))!.click();
    await fixture.whenStable();
    http.expectNone({ method: 'POST' });
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('entre 0 et le reste');
  });

  it('lets a commercial read and print, but not deliver', async () => {
    const { el } = await setup('COMMERCIAL');
    expect(el.querySelector('input')).toBeNull();
    URL.createObjectURL = vi.fn(() => 'blob:bl');
    URL.revokeObjectURL = vi.fn();
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
    [...el.querySelectorAll('button')].find((b) => b.textContent === 'PDF')!.click();
    http.expectOne('/api/deliveries/5/pdf').flush(new Blob(['%PDF-']));
    expect(click).toHaveBeenCalled();
    click.mockRestore();
  });
});
