import { DatePipe, formatDate } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { Icon } from '../icon';
import { Dashboard as DashboardData, DashboardService, Finance, Forecast } from './dashboard.service';

const MONTH_NAMES = ['janv.', 'févr.', 'mars', 'avr.', 'mai', 'juin', 'juil.', 'août', 'sept.', 'oct.', 'nov.', 'déc.'];

// Graphique : 12 barres dans une zone de 600 × 200 (unités SVG, l'image s'adapte à la largeur).
const CHART_WIDTH = 600;
const CHART_HEIGHT = 160;
const SLOT = CHART_WIDTH / 12;

export function monthLabel(month: string): string {
  const [year, m] = month.split('-');
  return `${MONTH_NAMES[Number(m) - 1]} ${year.slice(2)}`;
}

@Component({
  selector: 'app-dashboard',
  imports: [DatePipe, Icon, RouterLink],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.css',
})
export class Dashboard {
  private readonly service = inject(DashboardService);

  protected readonly month = signal(formatDate(new Date(), 'yyyy-MM', 'en'));
  protected readonly data = signal<DashboardData | null>(null);
  // Trésorerie, dettes, résultat et échéances : réservé à l'admin (le serveur refuse aussi les autres rôles).
  protected readonly isAdmin = inject(AuthService).hasRole('ADMIN');
  protected readonly finance = signal<Finance | null>(null);
  protected readonly forecast = signal<Forecast | null>(null);
  protected readonly error = signal('');
  protected readonly monthLabel = monthLabel;
  protected readonly chartWidth = CHART_WIDTH;

  // Number() sert seulement à DESSINER (hauteur des barres) : aucun calcul d'argent ici,
  // les montants affichés restent les textes exacts envoyés par le serveur.
  protected readonly bars = computed(() => {
    const months = this.data()?.revenueByMonth ?? [];
    const max = Math.max(...months.map((m) => Number(m.exclVat)), 0);
    return months.map((m, i) => {
      const height = max > 0 ? (Number(m.exclVat) / max) * CHART_HEIGHT : 0;
      return {
        ...m,
        label: monthLabel(m.month),
        x: i * SLOT + SLOT * 0.15,
        width: SLOT * 0.7,
        y: 170 - height,
        height,
        current: m.month === this.data()?.month,
      };
    });
  });

  // Le mois survolé dans le graphique du CA : son montant s'affiche au-dessus de la barre.
  protected readonly hovered = signal<number | null>(null);

  // Évolution du CA par rapport au mois précédent, pour la pastille ↗ / ↘ (affichage seulement).
  // null si le mois précédent est inconnu ou à zéro : pas de pourcentage inventé.
  protected readonly revenueTrend = computed(() => {
    const d = this.data();
    const months = d?.revenueByMonth ?? [];
    const i = months.findIndex((m) => m.month === d?.month);
    const previous = i > 0 ? Number(months[i - 1].exclVat) : 0;
    if (i <= 0 || previous === 0) return null;
    const percent = ((Number(months[i].exclVat) - previous) / previous) * 100;
    return { down: percent < 0, label: `${percent >= 0 ? '+' : '−'}${Math.abs(percent).toFixed(1).replace('.', ',')} %` };
  });

  // Mini-graphique de la carte « Chiffre d'affaires » : les 12 mois, en barres de 0 à 28 px.
  protected readonly spark = computed(() => {
    const months = this.data()?.revenueByMonth ?? [];
    const max = Math.max(...months.map((m) => Number(m.exclVat)), 0);
    return months.map((m, i) => {
      const height = max > 0 ? Math.max((Number(m.exclVat) / max) * 28, 2) : 2;
      return { x: i * 6, y: 30 - height, height, current: m.month === this.data()?.month };
    });
  });

  protected readonly topBars = computed(() => {
    const top = this.data()?.topProducts ?? [];
    const max = Math.max(...top.map((t) => Number(t.exclVat)), 0);
    return top.map((t) => ({ ...t, percent: max > 0 ? (Number(t.exclVat) / max) * 100 : 0 }));
  });

  // Une barre par semaine : au-dessus de la ligne du zéro si le solde est positif, en dessous (en rouge) sinon.
  protected readonly forecastBars = computed(() => {
    const weeks = this.forecast()?.weeks ?? [];
    const values = weeks.map((w) => Number(w.balance));
    const top = Math.max(...values, 0);
    const range = top - Math.min(...values, 0) || 1;
    const zero = 10 + (top / range) * CHART_HEIGHT;
    const slot = CHART_WIDTH / Math.max(weeks.length, 1);
    return {
      zero,
      bars: weeks.map((w, i) => {
        const height = (Math.abs(values[i]) / range) * CHART_HEIGHT;
        return { ...w, x: i * slot + slot * 0.15, width: slot * 0.7, y: values[i] >= 0 ? zero - height : zero, height, label: `S${i + 1}` };
      }),
    };
  });

  constructor() {
    this.load();
    if (this.isAdmin) {
      this.service.forecast().subscribe({
        next: (f) => this.forecast.set(f),
        error: () => this.error.set('Impossible de calculer la prévision de trésorerie.'),
      });
    }
  }

  protected changeMonth(event: Event) {
    const value = (event.target as HTMLInputElement).value;
    if (!/^\d{4}-\d{2}$/.test(value)) return;
    this.month.set(value);
    this.load();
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
