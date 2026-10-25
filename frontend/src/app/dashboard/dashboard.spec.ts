import { formatDate } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, UrlTree, provideRouter } from '@angular/router';
import { homeFor, roleGuard } from '../auth/auth.guard';
import { AuthService, Role } from '../auth/auth.service';
import { signInAs } from '../testing';
import { Dashboard, monthLabel } from './dashboard';
import { Dashboard as DashboardData } from './dashboard.service';

const MONTHS = Array.from({ length: 12 }, (_, i) => {
  const m = String(i + 1).padStart(2, '0');
  return { month: `2026-${m}`, exclVat: i === 9 ? '3466.25' : i === 8 ? '1000.00' : '0.00' };
});

const DATA: DashboardData = {
  month: '2026-10',
  revenueExclVat: '3466.25',
  collected: '1547.50',
  outstanding: '2612.00',
  overdueInvoices: 1,
  orders: 3,
  quotesWaiting: 0,
  stockAlerts: 0,
  revenueByMonth: MONTHS,
  topProducts: [
    { reference: 'EX-TOLE-01', name: 'Tôle', quantity: '39.75', exclVat: '3378.75' },
    { reference: 'EX-VIS-01', name: 'Vis', quantity: '250', exclVat: '87.50' },
  ],
  grossMargin: '345.61',
  marginOrders: 1,
  stockValue: '4791.61',
};

describe('Tableau de bord', () => {
  let http: HttpTestingController;

  function configure(role: Role) {
    signInAs(role);
    TestBed.configureTestingModule({
      imports: [Dashboard],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
  }

  afterEach(() => sessionStorage.clear());

  async function setup() {
    configure('ADMIN');
    const fixture = TestBed.createComponent(Dashboard);
    const el = fixture.nativeElement as HTMLElement;
    const thisMonth = formatDate(new Date(), 'yyyy-MM', 'en');
    http.expectOne((r) => r.url === '/api/dashboard' && r.params.get('month') === thisMonth).flush(DATA);
    await fixture.whenStable();
    return { fixture, el };
  }

  it('writes months in short French', () => {
    expect(monthLabel('2026-10')).toBe('oct. 26');
    expect(monthLabel('2025-02')).toBe('févr. 25');
  });

  it('shows the key figures exactly as the server sent them', async () => {
    const { el } = await setup();
    const cards = el.querySelector('.cards')!.textContent!;
    expect(cards).toContain('3466.25');
    expect(cards).toContain('2612.00');
    expect(cards).toContain('345.61');
    expect(cards).toContain('sur 1 commande(s)');
    expect(cards).toContain('4791.61');
    expect(el.querySelectorAll('.card.alert').length).toBe(1); // 1 facture en retard, 0 alerte de stock
  });

  it('draws 12 bars, the tallest for the best month, the chosen month highlighted', async () => {
    const { el } = await setup();
    const bars = [...el.querySelectorAll<SVGRectElement>('svg rect')];
    expect(bars.length).toBe(12);
    const heights = bars.map((b) => Number(b.getAttribute('height')));
    expect(Math.max(...heights)).toBe(heights[9]);
    expect(heights[0]).toBe(0);
    expect(bars[9].classList).toContain('current');
    expect(el.querySelector('details tbody')?.textContent).toContain('3466.25');
  });

  it('shows top products with proportional bars', async () => {
    const { el } = await setup();
    const widths = [...el.querySelectorAll<HTMLElement>('.top .bar span')].map((s) => s.style.width);
    expect(widths[0]).toBe('100%');
    expect(parseFloat(widths[1])).toBeLessThan(5);
  });

  it('reloads when another month is chosen', async () => {
    const { el } = await setup();
    const input = el.querySelector<HTMLInputElement>('input[type="month"]')!;
    input.value = '2026-09';
    input.dispatchEvent(new Event('change'));
    http.expectOne((r) => r.params.get('month') === '2026-09').flush({ ...DATA, month: '2026-09', topProducts: [] });
  });

  it('sends each role to its own home page', () => {
    configure('MAGASINIER');
    const auth = TestBed.inject(AuthService);
    expect(homeFor(auth)).toBe('/stock');
    const result = TestBed.runInInjectionContext(() => roleGuard('ADMIN', 'COMMERCIAL')({} as never, {} as never)) as UrlTree;
    expect(TestBed.inject(Router).serializeUrl(result)).toBe('/stock');
  });
});
