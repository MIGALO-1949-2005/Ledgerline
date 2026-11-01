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

// Septembre (i = 8) puis octobre (i = 9), le mois affiché ; les autres mois sont vides.
const MONTHS = Array.from({ length: 12 }, (_, i) => {
  const m = String(i + 1).padStart(2, '0');
  if (i === 9) return { month: `2026-${m}`, exclVat: '3466.25', inclVat: '4159.50', collected: '1547.50', outstanding: '2612.00', margin: '345.61' };
  if (i === 8) return { month: `2026-${m}`, exclVat: '1000.00', inclVat: '1200.00', collected: '2500.00', outstanding: '1000.00', margin: '300.00' };
  return { month: `2026-${m}`, exclVat: '0.00', inclVat: '0.00', collected: '0.00', outstanding: '0.00', margin: '0.00' };
});

// Les dernières factures (le tableau du bas).
const RECENT = {
  content: [
    { id: 7, number: 'FAC-00007', orderId: 4, orderNumber: 'CMD-00004', partnerName: 'Client Exemple Gamma', issuedOn: '2026-10-25', dueOn: '2026-11-24', totalInclVat: '547.50', paid: '0.00', remaining: '547.50', status: 'NON_PAYEE', overdue: false },
    { id: 6, number: 'FAC-00006', orderId: 38, orderNumber: 'CMD-00038', partnerName: 'Client Exemple Alpha', issuedOn: '2026-10-25', dueOn: '2026-11-24', totalInclVat: '3612.00', paid: '1100.00', remaining: '2512.00', status: 'PARTIELLE', overdue: false },
  ],
  page: 0,
  size: 20,
  totalElements: 2,
  totalPages: 1,
};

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
    for (const r of http.match((r) => r.url === '/api/invoices')) r.flush(RECENT);
    await fixture.whenStable();
    return { fixture, el };
  }

  it('writes months in short French', () => {
    expect(monthLabel('2026-10')).toBe('oct. 26');
    expect(monthLabel('2025-02')).toBe('févr. 25');
  });

  it('shows the 4 big figures and the activity strip exactly as the server sent them', async () => {
    const { el } = await setup();
    const kpis = el.querySelector('.kpis')!.textContent!;
    for (const v of ['3466.25', '1547.50', '2612.00', '345.61', 'sur 1 commande(s)']) expect(kpis).toContain(v);
    expect(el.querySelector('.cards.strip')!.textContent).toContain('4791.61');
    expect(el.querySelectorAll('.card.alert').length).toBe(1); // 1 facture en retard, 0 alerte de stock
  });

  it('gives each big figure its trend against the previous month, green only when it is good news', async () => {
    const { el } = await setup();
    const trends = [...el.querySelectorAll('.kpi')].map((k) => k.querySelector('.trend')!);
    expect(trends.map((t) => t.textContent!.trim())).toEqual(['+246,6 %', '−38,1 %', '+161,2 %', '+15,2 %']);
    // Encaissé en baisse : mauvais ; reste à encaisser en hausse : mauvais aussi (plus d'argent dû).
    expect(trends.map((t) => t.classList.contains('bad'))).toEqual([false, true, true, false]);
    const spark = [...el.querySelectorAll('.kpi')[0].querySelectorAll('.spark rect')];
    expect(spark).toHaveLength(8); // les 8 derniers mois, comme la maquette
    expect(spark.map((r) => r.classList.contains('current'))).toEqual([false, false, false, false, false, false, false, true]);
  });

  it('draws invoiced and collected for 12 months, on the same scale', async () => {
    const { el } = await setup();
    const section = el.querySelector('section[aria-labelledby="chart-title"]')!;
    const invoiced = [...section.querySelectorAll<SVGRectElement>('rect.invoiced')].map((b) => Number(b.getAttribute('height')));
    const collected = [...section.querySelectorAll<SVGRectElement>('rect.collected')];
    expect(invoiced).toHaveLength(12);
    expect(collected).toHaveLength(12);
    expect(Math.max(...invoiced)).toBe(invoiced[9]); // 4159.50 TTC, le plus grand montant
    expect(Number(collected[8].getAttribute('height'))).toBeGreaterThan(Number(collected[9].getAttribute('height')));
    expect(collected[9].classList).toContain('current');
    const table = section.querySelector('details tbody')!.textContent!;
    for (const v of ['3466.25', '4159.50', '1547.50']) expect(table).toContain(v);
  });

  it('shows the amounts of the hovered month and dims the others', async () => {
    const { fixture, el } = await setup();
    const section = el.querySelector('section[aria-labelledby="chart-title"]')!;
    section.querySelectorAll('rect.hit')[9].dispatchEvent(new MouseEvent('mouseenter'));
    await fixture.whenStable();
    const tip = section.querySelector('.tip')!.textContent!;
    expect(tip).toContain('facturé 4159.50');
    expect(tip).toContain('encaissé 1547.50');
    const months = section.querySelectorAll('g.month');
    expect(months[0].classList).toContain('dim');
    expect(months[9].classList).not.toContain('dim');
  });

  it('lists the latest invoices with their status and a link', async () => {
    const { el } = await setup();
    const rows = [...el.querySelectorAll('section.recent tbody tr')];
    expect(rows).toHaveLength(2);
    expect(rows[1].textContent).toContain('FAC-00006');
    expect(rows[1].textContent).toContain('Partiellement payée');
    expect(rows[1].textContent).toContain('2512.00');
    expect(rows[1].querySelector('a')?.getAttribute('href')).toBe('/invoices/6');
  });

  it('searches the latest invoices from the top bar', async () => {
    const { el } = await setup();
    const input = el.querySelector<HTMLInputElement>('.topbar input[type="search"]')!;
    input.value = 'Alpha';
    input.dispatchEvent(new Event('input'));
    await new Promise((r) => setTimeout(r, 350)); // attente avant d'interroger le serveur
    const req = http.expectOne((r) => r.url === '/api/invoices' && r.params.get('q') === 'Alpha');
    expect(req.request.params.get('sort')).toBe('issuedOn');
  });

  it('shows top products with proportional bars', async () => {
    const { el } = await setup();
    const widths = [...el.querySelectorAll<HTMLElement>('.top .bar span')].map((s) => s.style.width);
    expect(widths[0]).toBe('100%');
    expect(parseFloat(widths[1])).toBeLessThan(5);
  });

  it('reloads when another month is chosen', async () => {
    const { el } = await setup();
    const input = el.querySelector<HTMLInputElement>('.topbar app-date-field input[type="text"]')!;
    input.value = '09/2026';
    input.dispatchEvent(new Event('input'));
    input.dispatchEvent(new Event('blur'));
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
    const columns = [...section.querySelectorAll('g.col')];
    expect(columns).toHaveLength(3);
    expect(columns.map((c) => c.classList.contains('negative'))).toEqual([false, true, false]);
    // Sans survol, la semaine la plus basse est mise en avant, avec son solde dans la pastille.
    expect(columns.map((c) => c.classList.contains('highlighted'))).toEqual([false, true, false]);
    expect(section.querySelector('.tip.pill')?.textContent?.trim()).toBe('-800.00');
    // Zéro à 10 + 1200 / 2000 × 160 = 106 : les points d'un solde positif sont au-dessus, ceux d'un négatif en dessous.
    const ys = (c: Element) => [...c.querySelectorAll('rect.pip')].map((r) => Number(r.getAttribute('y')));
    expect(ys(columns[0]).every((y) => y < 106)).toBe(true);
    expect(ys(columns[1]).every((y) => y > 106)).toBe(true);
    expect(ys(columns[0]).length).toBeGreaterThan(ys(columns[2]).length); // 1200 > 400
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
