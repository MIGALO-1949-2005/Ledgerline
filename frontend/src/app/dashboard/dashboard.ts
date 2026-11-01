import { DatePipe, NgTemplateOutlet, formatDate } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { catchError, debounce, map, of, switchMap, timer } from 'rxjs';
import { AuthService } from '../auth/auth.service';
import { saveFile } from '../download';
import { Icon } from '../icon';
import { InvoiceQuery, InvoicingService, STATUS_LABEL } from '../invoicing/invoicing.service';
import { DateField } from '../date-field/date-field';
import { CountUp } from './count-up';
import { Dashboard as DashboardData, DashboardService, Finance, Forecast, MonthFigures } from './dashboard.service';

const MONTH_NAMES = ['janv.', 'févr.', 'mars', 'avr.', 'mai', 'juin', 'juil.', 'août', 'sept.', 'oct.', 'nov.', 'déc.'];

// Graphiques : dans une zone de 600 × 200 (unités SVG, l'image s'adapte à la largeur).
const CHART_WIDTH = 600;
const CHART_HEIGHT = 160;
const SLOT = CHART_WIDTH / 12;
const DOT = 12; // écart entre deux points des colonnes de la prévision

export function monthLabel(month: string): string {
  const [year, m] = month.split('-');
  return `${MONTH_NAMES[Number(m) - 1]} ${year.slice(2)}`;
}

type Series = 'exclVat' | 'collected' | 'outstanding' | 'margin';

// Les 4 grands chiffres du haut, comme la maquette. upIsGood : une hausse est-elle une bonne nouvelle ?
// (Pour le reste à encaisser, non : plus d'argent dû, c'est moins bien.)
const KPIS: { key: Series; label: string; icon: string; upIsGood: boolean }[] = [
  { key: 'exclVat', label: "Chiffre d'affaires HT", icon: 'receipt', upIsGood: true },
  { key: 'collected', label: 'Encaissé', icon: 'banknote', upIsGood: true },
  { key: 'outstanding', label: 'Reste à encaisser', icon: 'hourglass', upIsGood: false },
  { key: 'margin', label: 'Marge brute', icon: 'percent', upIsGood: true },
];

@Component({
  selector: 'app-dashboard',
  imports: [CountUp, DateField, DatePipe, Icon, NgTemplateOutlet, RouterLink],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.css',
})
export class Dashboard {
  private readonly service = inject(DashboardService);
  private readonly invoicing = inject(InvoicingService);

  protected readonly month = signal(formatDate(new Date(), 'yyyy-MM', 'en'));
  protected readonly data = signal<DashboardData | null>(null);
  // Trésorerie, dettes, résultat et échéances : réservé à l'admin (le serveur refuse aussi les autres rôles).
  protected readonly isAdmin = inject(AuthService).hasRole('ADMIN');
  protected readonly finance = signal<Finance | null>(null);
  protected readonly forecast = signal<Forecast | null>(null);
  protected readonly error = signal('');
  protected readonly monthLabel = monthLabel;
  protected readonly chartWidth = CHART_WIDTH;
  protected readonly statusLabel = STATUS_LABEL;

  // Number() sert seulement à DESSINER (hauteurs) et aux pourcentages d'évolution : aucun calcul d'argent ici,
  // les montants affichés restent les textes exacts envoyés par le serveur.
  private readonly months = computed<MonthFigures[]>(() => this.data()?.revenueByMonth ?? []);
  private readonly current = computed(() => this.months().findIndex((m) => m.month === this.data()?.month));

  // Les 4 grands chiffres : valeur exacte du serveur, évolution vs le mois précédent, mini-graphique des 12 mois.
  protected readonly kpis = computed(() => {
    const d = this.data();
    if (!d) return [];
    const values: Record<Series, string> = {
      exclVat: d.revenueExclVat,
      collected: d.collected,
      outstanding: d.outstanding,
      margin: d.grossMargin,
    };
    return KPIS.map((k) => ({ ...k, value: values[k.key], trend: this.trend(k.key, k.upIsGood), spark: this.spark(k.key) }));
  });

  // Évolution par rapport au mois précédent. null si ce mois est inconnu ou à zéro : pas de pourcentage inventé.
  private trend(key: Series, upIsGood: boolean) {
    const months = this.months();
    const i = this.current();
    const previous = i > 0 ? Number(months[i - 1][key]) : 0;
    if (i <= 0 || previous === 0) return null;
    const percent = ((Number(months[i][key]) - previous) / Math.abs(previous)) * 100;
    const up = percent >= 0;
    return { up, good: up === upIsGood, label: `${up ? '+' : '−'}${Math.abs(percent).toFixed(1).replace('.', ',')} %` };
  }

  // Mini-graphique, comme la maquette : les 8 derniers mois en barres grises, le mois choisi (le dernier) en orange.
  // Un mois vide reste un petit trait gris : on n'invente pas de hauteur.
  private spark(key: Series) {
    const values = this.months().slice(-8).map((m) => Math.max(Number(m[key]), 0));
    const max = Math.max(...values, 0);
    return values.map((v, i) => {
      const height = max > 0 ? Math.max((v / max) * 28, 4) : 4;
      return { x: i * 9, y: 30 - height, height, current: i === values.length - 1 };
    });
  }

  // Le mois survolé dans le graphique « Facturé et encaissé » : ses montants s'affichent au-dessus.
  protected readonly hovered = signal<number | null>(null);

  // Par mois : le facturé TTC (derrière, clair) et l'encaissé (devant, orange), à la même échelle.
  protected readonly bars = computed(() => {
    const months = this.months();
    const max = Math.max(...months.flatMap((m) => [Number(m.inclVat), Number(m.collected)]), 0);
    const h = (v: string) => (max > 0 ? (Math.max(Number(v), 0) / max) * CHART_HEIGHT : 0);
    return months.map((m, i) => ({
      ...m,
      label: monthLabel(m.month),
      x: i * SLOT + SLOT * 0.2,
      width: SLOT * 0.6,
      invoicedHeight: h(m.inclVat),
      collectedHeight: h(m.collected),
      current: m.month === this.data()?.month,
    }));
  });

  protected readonly topBars = computed(() => {
    const top = this.data()?.topProducts ?? [];
    const max = Math.max(...top.map((t) => Number(t.exclVat)), 0);
    return top.map((t) => ({ ...t, percent: max > 0 ? (Number(t.exclVat) / max) * 100 : 0 }));
  });

  // Prévision en colonnes de points (comme « Customer Growth » de la maquette) : au-dessus du zéro si le solde
  // est positif, en dessous sinon. La semaine survolée (sinon la plus basse) est mise en avant.
  protected readonly hoveredWeek = signal<number | null>(null);
  protected readonly forecastColumns = computed(() => {
    const weeks = this.forecast()?.weeks ?? [];
    const values = weeks.map((w) => Number(w.balance));
    const top = Math.max(...values, 0);
    const range = top - Math.min(...values, 0) || 1;
    const zero = 10 + (top / range) * CHART_HEIGHT;
    const slot = CHART_WIDTH / Math.max(weeks.length, 1);
    const lowest = values.indexOf(Math.min(...values));
    const highlighted = this.hoveredWeek() ?? lowest;
    return {
      zero,
      highlighted,
      columns: weeks.map((w, i) => {
        const count = Math.max(Math.round(((Math.abs(values[i]) / range) * CHART_HEIGHT) / DOT), 1);
        const sign = values[i] >= 0 ? -1 : 1;
        const x = i * slot + slot / 2;
        return {
          ...w,
          x,
          slot,
          label: `S${i + 1}`,
          dots: Array.from({ length: count }, (_, k) => zero + sign * (k * DOT + DOT / 2)),
          // La pastille se met en haut de la colonne (le bout pour un solde positif, la ligne du zéro sinon).
          tipY: values[i] >= 0 ? zero - count * DOT : zero,
          highlighted: i === highlighted,
        };
      }),
    };
  });

  // Dernières factures (le tableau du bas) : la recherche de la barre du haut et celle du tableau sont la même.
  protected readonly search = signal('');
  protected readonly recent = toSignal(
    toObservable(this.search).pipe(
      debounce((q) => (q ? timer(300) : of(0))),
      switchMap((q) =>
        this.invoicing.invoices(this.recentQuery(q)).pipe(
          map((page) => page.content.slice(0, 5)),
          catchError(() => of([])),
        ),
      ),
    ),
    { initialValue: [] },
  );

  constructor() {
    this.load();
    if (this.isAdmin) {
      this.service.forecast().subscribe({
        next: (f) => this.forecast.set(f),
        error: () => this.error.set('Impossible de calculer la prévision de trésorerie.'),
      });
    }
  }

  protected changeMonth(value: string) {
    if (!/^\d{4}-\d{2}$/.test(value)) return;
    this.month.set(value);
    this.load();
  }

  protected typeSearch(event: Event) {
    this.search.set((event.target as HTMLInputElement).value);
  }

  protected exportCsv() {
    this.invoicing.exportCsv(this.recentQuery(this.search())).subscribe({
      next: (blob) => saveFile(blob, 'factures.csv'),
      error: () => this.error.set("L'export a échoué."),
    });
  }

  private recentQuery(q: string): InvoiceQuery {
    return { q, status: '', from: '', to: '', sort: 'issuedOn', dir: 'desc', page: 0 };
  }

  private load() {
    this.error.set('');
    this.service.dashboard(this.month()).subscribe({
      next: (d) => this.data.set(d),
      error: () => this.error.set('Impossible de charger le tableau de bord.'),
    });
    if (this.isAdmin) {
      this.service.finance(this.month()).subscribe({
        next: (f) => this.finance.set(f),
        error: () => this.error.set('Impossible de charger les finances.'),
      });
    }
  }
}
