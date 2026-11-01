import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ConfirmService } from '../confirm/confirm.service';
import { signInAs } from '../testing';
import { Assets } from './assets';
import { FixedAsset } from './assets.service';

const LAPTOP: FixedAsset = {
  id: 1,
  name: 'Ordinateur portable',
  category: 'INFORMATIQUE',
  acquiredOn: '2026-04-10',
  cost: '12000.00',
  vatRate: '20',
  vat: '2400.00',
  usefulLifeYears: 3,
  netBookValue: '9000.00',
  plan: [
    { year: 2026, amount: '3000.00', accumulated: '3000.00', netValue: '9000.00', booked: true },
    { year: 2027, amount: '4000.00', accumulated: '7000.00', netValue: '5000.00', booked: false },
  ],
};

describe('Assets', () => {
  let http: HttpTestingController;

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
    sessionStorage.clear();
  });

  async function setup() {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date(2026, 9, 30));
    signInAs('ADMIN');
    TestBed.configureTestingModule({ imports: [Assets], providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Assets);
    await fixture.whenStable();
    http.expectOne('/api/fixed-assets').flush([LAPTOP]);
    await fixture.whenStable();
    return { fixture, el: fixture.nativeElement as HTMLElement };
  }

  it('lists the assets with their net value and plan', async () => {
    const { el } = await setup();
    const row = el.querySelector('table.assets tbody tr')!.textContent!;
    expect(row).toContain('Ordinateur portable');
    expect(row).toContain('9000.00');
    expect(el.querySelector('table.plan')?.textContent).toContain('5000.00');
  });

  it('sends a new asset with a decimal comma turned into a dot', async () => {
    const { fixture, el } = await setup();
    const type = (name: string, value: string) => {
      const input = el.querySelector<HTMLInputElement>(`input[formControlName="${name}"]`)!;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    };
    type('name', 'Bureau');
    type('cost', '4500,50');
    el.querySelector<HTMLButtonElement>('form button[type="submit"]')!.click();
    const req = http.expectOne({ method: 'POST', url: '/api/fixed-assets' });
    expect(req.request.body).toEqual({
      name: 'Bureau',
      category: 'INFORMATIQUE',
      acquiredOn: '2026-10-30',
      cost: '4500.50',
      vatRate: '20',
      usefulLifeYears: 3,
    });
    req.flush({ ...LAPTOP, id: 2, name: 'Bureau', cost: '4500.50', vat: '900.10' });
    http.expectOne('/api/fixed-assets').flush([LAPTOP]);
    await fixture.whenStable();
    expect(el.querySelector('[role="status"]')?.textContent).toContain('« Bureau » enregistré');
  });

  it('books the year after confirmation and shows a refusal', async () => {
    const { fixture, el } = await setup();
    vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValue(true);
    const button = [...el.querySelectorAll('button')].find((b) => b.textContent?.includes('Passer les dotations'))!;
    button.click();
    await fixture.whenStable();
    http.expectOne({ method: 'POST', url: '/api/fixed-assets/depreciation?year=2026' }).flush({ year: 2026, assets: 1, total: '3000.00' });
    http.expectOne('/api/fixed-assets').flush([LAPTOP]);
    await fixture.whenStable();
    expect(el.querySelector('[role="status"]')?.textContent).toContain('Dotations 2026 passées : 1 bien(s), 3000.00 DH');

    button.click();
    await fixture.whenStable();
    http
      .expectOne('/api/fixed-assets/depreciation?year=2026')
      .flush({ message: 'Aucune dotation à passer pour 2026.' }, { status: 409, statusText: 'Conflict' });
    await fixture.whenStable();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('Aucune dotation à passer pour 2026.');
  });
});
