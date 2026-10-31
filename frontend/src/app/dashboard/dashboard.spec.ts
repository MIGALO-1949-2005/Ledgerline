import { formatDate } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, UrlTree, provideRouter } from '@angular/router';
import { homeFor, roleGuard } from '../auth/auth.guard';
import { AuthService, Role } from '../auth/auth.service';
import { signInAs } from '../testing';
import { Dashboard, monthLabel } from './dashboard';
import { Dashboard as DashboardData, Finance, Forecast } from './dashboard.service';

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

const FINANCE: Finance = {
  month: '2026-10',
  at: '2026-10-29',
  bank: '470.50',
  till: '0.00',
  chequesToCash: '200.00',
  receivables: '3124.00',
  supplierDebts: '3132.00',
  payrollDebts: '0.00',
  monthResult: '-1200.00',
  yearResult: '4659.11',
  deadlines: [
    { dueOn: '2026-10-10', kind: 'CNSS', label: 'CNSS 09/2026', amount: '2278.80', late: true },
    { dueOn: '2026-11-15', kind: 'FOURNISSEUR', label: 'Facture FV-EXEMPLE-01 – Fournisseur Exemple Beta', amount: '1152.00', late: false },
  ],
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

  // 3 semaines suffisent au test (le serveur en envoie 13) : la 2e passe dans le rouge.
  const FORECAST: Forecast = {
    at: '2026-10-30',
    opening: '1000.00',
    weeks: [
      { from: '2026-10-30', to: '2026-11-05', inflow: '500.00', outflow: '300.00', balance: '1200.00', negative: false },
      { from: '2026-11-06', to: '2026-11-12', inflow: '0.00', outflow: '2000.00', balance: '-800.00', negative: true },
      { from: '2026-11-13', to: '2026-11-19', inflow: '1200.00', outflow: '0.00', balance: '400.00', negative: false },
    ],
    lowest: '-800.00',
    lowestOn: '2026-11-12',
  };

  async function setup(role: Role = 'ADMIN', finance: Finance = FINANCE, forecast: Forecast = FORECAST) {
    configure(role);
    const fixture = TestBed.createComponent(Dashboard);
    const el = fixture.nativeElement as HTMLElement;
    const thisMonth = formatDate(new Date(), 'yyyy-MM', 'en');
    http.expectOne((r) => r.url === '/api/dashboard' && r.params.get('month') === thisMonth).flush(DATA);
    if (role === 'ADMIN') {
      http.expectOne((r) => r.url === '/api/dashboard/finance' && r.params.get('month') === thisMonth).flush(finance);
      http.expectOne('/api/dashboard/forecast').flush(forecast);
    }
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
    const bars = [...el.querySelectorAll<SVGRectElement>('section[aria-labelledby="chart-title"] svg rect')];
    expect(bars.length).toBe(12);
    const heights = bars.map((b) => Number(b.getAttribute('height')));
    expect(Math.max(...heights)).toBe(heights[9]);
    expect(heights[0]).toBe(0);
    expect(bars[9].classList).toContain('current');
    expect(el.querySelector('section[aria-labelledby="chart-title"] details tbody')?.textContent).toContain('3466.25');
  });

  it('shows the revenue trend against the previous month, with an arrow', async () => {
    const { el } = await setup();
    const trend = el.querySelector('.trend')!;
    expect(trend.textContent).toContain('+246,6 %'); // 1000.00 → 3466.25
    expect(trend.classList).not.toContain('down');
    expect(el.querySelectorAll('.spark rect').length).toBe(12);
  });

  it('shows the amount above the hovered bar and dims the others', async () => {
    const { fixture, el } = await setup();
    const bars = [...el.querySelectorAll<SVGRectElement>('section[aria-labelledby="chart-title"] svg rect')];
    bars[9].dispatchEvent(new MouseEvent('mouseenter'));
    await fixture.whenStable();
    expect(el.querySelector('.tip')?.textContent?.trim()).toBe('3466.25');
    expect(bars[0].classList).toContain('dim');
    expect(bars[9].classList).not.toContain('dim');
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
    http.expectOne((r) => r.url === '/api/dashboard' && r.params.get('month') === '2026-09').flush({ ...DATA, month: '2026-09', topProducts: [] });
    http.expectOne((r) => r.url === '/api/dashboard/finance' && r.params.get('month') === '2026-09').flush(FINANCE);
  });

  it('shows the finances to the admin, late deadlines first and in red', async () => {
    const { el } = await setup();
    const section = el.querySelector('section[aria-labelledby="finance-title"]')!;
    expect(section.querySelector('h3')?.textContent).toContain('29/10/2026');
    expect(section.textContent).toContain('470.50');
    expect(section.querySelector('.cards')?.textContent).toMatch(/Résultat du mois\s*-1200\.00/);
    const rows = [...section.querySelectorAll('table.deadlines tbody tr')];
    expect(rows[0].classList).toContain('late');
    expect(rows[0].textContent).toContain('10/10/2026 · en retard');
    expect(rows[1].classList).not.toContain('late');
  });

  it('never asks for the finances when the user is not an admin', async () => {
    const { el } = await setup('COMMERCIAL');
    expect(el.querySelector('section[aria-labelledby="finance-title"]')).toBeNull();
    http.expectNone('/api/dashboard/finance');
    http.expectNone('/api/dashboard/forecast');
  });

  it('forecasts the cash week by week and warns before it goes into the red', async () => {
    const { el } = await setup();
    const section = el.querySelector('section.forecast')!;
    expect(section.querySelector('[role="status"]')?.textContent).toContain('Point le plus bas : -800.00 le 12/11/2026');
    expect(section.querySelector('[role="status"]')?.textContent).toContain('dans le rouge');
    const bars = [...section.querySelectorAll('svg rect')];
    expect(bars).toHaveLength(3);
    expect(bars.map((b) => b.classList.contains('negative'))).toEqual([false, true, false]);
    // Zéro à 10 + 1200 / 2000 × 160 = 106 : la barre positive finit sur la ligne, la négative en part.
    expect(Number(bars[0].getAttribute('y')) + Number(bars[0].getAttribute('height'))).toBeCloseTo(106);
    expect(Number(bars[1].getAttribute('y'))).toBeCloseTo(106);
    expect(section.querySelector('table.weeks tbody tr.late')?.textContent).toContain('-800.00');
  });

  it('sends each role to its own home page', () => {
    configure('MAGASINIER');
    const auth = TestBed.inject(AuthService);
    expect(homeFor(auth)).toBe('/stock');
    const result = TestBed.runInInjectionContext(() => roleGuard('ADMIN', 'COMMERCIAL')({} as never, {} as never)) as UrlTree;
    expect(TestBed.inject(Router).serializeUrl(result)).toBe('/stock');
  });
});
