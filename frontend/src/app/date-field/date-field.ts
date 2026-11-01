import { Component, ElementRef, Injector, afterNextRender, booleanAttribute, computed, forwardRef, inject, input, model, signal } from '@angular/core';
import { ControlValueAccessor, NG_VALUE_ACCESSOR } from '@angular/forms';
import { Icon } from '../icon';

// Notre calendrier, à la place de celui du navigateur (qui suit la langue et le thème de l'ordinateur) :
// en français, la semaine commence le lundi, aux couleurs de l'appli, utilisable entièrement au clavier.
// La valeur reste un texte « AAAA-MM-JJ » (ou « AAAA-MM » en mode mois), comme partout dans l'appli et l'API :
// aucun objet Date ne traverse un fuseau horaire, on ne fait que du calcul de calendrier.

const MONTHS = ['janvier', 'février', 'mars', 'avril', 'mai', 'juin', 'juillet', 'août', 'septembre', 'octobre', 'novembre', 'décembre'];
const MONTHS_SHORT = ['janv.', 'févr.', 'mars', 'avr.', 'mai', 'juin', 'juil.', 'août', 'sept.', 'oct.', 'nov.', 'déc.'];
const DAYS = ['lundi', 'mardi', 'mercredi', 'jeudi', 'vendredi', 'samedi', 'dimanche'];

const pad = (n: number) => String(n).padStart(2, '0');
const iso = (y: number, m: number, d: number) => `${y}-${pad(m)}-${pad(d)}`; // m de 1 à 12
const daysIn = (y: number, m: number) => new Date(Date.UTC(y, m, 0)).getUTCDate();

function todayIso(): string {
  const t = new Date();
  return iso(t.getFullYear(), t.getMonth() + 1, t.getDate());
}

// Ajoute des jours à « AAAA-MM-JJ » (en UTC : pas de piège d'heure d'été).
function addDays(date: string, days: number): string {
  const [y, m, d] = date.split('-').map(Number);
  const t = new Date(Date.UTC(y, m - 1, d + days));
  return iso(t.getUTCFullYear(), t.getUTCMonth() + 1, t.getUTCDate());
}

// Ajoute des mois en gardant le jour s'il existe (31 janvier + 1 mois → 28 ou 29 février).
function addMonths(date: string, months: number): string {
  const [y, m, d] = date.split('-').map(Number);
  const total = y * 12 + (m - 1) + months;
  const ny = Math.floor(total / 12);
  const nm = (total % 12) + 1;
  return iso(ny, nm, Math.min(d, daysIn(ny, nm)));
}

// Lundi = 0 … dimanche = 6.
function weekday(date: string): number {
  const [y, m, d] = date.split('-').map(Number);
  return (new Date(Date.UTC(y, m - 1, d)).getUTCDay() + 6) % 7;
}

// « 05/11/2026 » → « 2026-11-05 » ; « 11/2026 » → « 2026-11 » (mode mois). null si ce n'est pas une vraie date.
export function parseFrench(text: string, mode: 'date' | 'month'): string | null {
  const t = text.trim();
  if (mode === 'month') {
    const m = /^(\d{1,2})[/.-](\d{4})$/.exec(t);
    if (!m || +m[1] < 1 || +m[1] > 12) return null;
    return `${m[2]}-${pad(+m[1])}`;
  }
  const m = /^(\d{1,2})[/.-](\d{1,2})[/.-](\d{4})$/.exec(t);
  if (!m) return null;
  const [d, mo, y] = [+m[1], +m[2], +m[3]];
  if (mo < 1 || mo > 12 || d < 1 || d > daysIn(y, mo)) return null;
  return iso(y, mo, d);
}

export function formatFrench(value: string, mode: 'date' | 'month'): string {
  if (!value) return '';
  const [y, m, d] = value.split('-');
  return mode === 'month' ? `${m}/${y}` : `${d}/${m}/${y}`;
}

@Component({
  selector: 'app-date-field',
  imports: [Icon],
  templateUrl: './date-field.html',
  styleUrl: './date-field.css',
  providers: [{ provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => DateField), multi: true }],
  host: { '(document:pointerdown)': 'pointerOutside($event)' },
})
export class DateField implements ControlValueAccessor {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);

  readonly mode = input<'date' | 'month'>('date');
  readonly min = input<string | null | undefined>(null);
  readonly max = input<string | null | undefined>(null);
  // Pour un formulaire lu par ses noms de champs (ex. l'avoir fournisseur) : un champ caché porte la valeur.
  readonly name = input<string | null>(null);
  readonly clearable = input(false, { transform: booleanAttribute }); // <app-date-field clearable /> suffit
  // [(value)] ou (valueChange) pour les pages sans formulaire réactif ; formControlName pour les autres.
  readonly value = model('');

  protected readonly open = signal(false);
  protected readonly disabled = signal(false);
  protected readonly invalid = signal(false);
  // La date (ou le mois) qui a le focus dans le calendrier, et donc le mois affiché.
  protected readonly focused = signal(todayIso());
  protected readonly typed = signal<string | null>(null); // ce que l'utilisateur tape, tant qu'il n'a pas validé

  protected readonly text = computed(() => this.typed() ?? formatFrench(this.value(), this.mode()));
  protected readonly placeholder = computed(() => (this.mode() === 'month' ? 'mm/aaaa' : 'jj/mm/aaaa'));
  protected readonly weekdays = DAYS.map((d) => d.slice(0, 2));

  protected readonly title = computed(() => {
    const [y, m] = this.focused().split('-').map(Number);
    return this.mode() === 'month' ? String(y) : `${MONTHS[m - 1]} ${y}`;
  });

  // 6 semaines × 7 jours autour du mois affiché (les jours des mois voisins sont grisés).
  protected readonly weeks = computed(() => {
    const [y, m] = this.focused().split('-').map(Number);
    const first = iso(y, m, 1);
    const start = addDays(first, -weekday(first));
    const today = todayIso();
    const days = Array.from({ length: 42 }, (_, i) => {
      const date = addDays(start, i);
      const [dy, dm, dd] = date.split('-').map(Number);
      return {
        date,
        day: dd,
        label: `${DAYS[weekday(date)]} ${dd} ${MONTHS[dm - 1]} ${dy}`,
        outside: dm !== m,
        today: date === today,
        selected: date === this.value(),
        disabled: this.outOfRange(date),
      };
    });
    return Array.from({ length: 6 }, (_, w) => days.slice(w * 7, w * 7 + 7));
  });

  // Mode mois : les 12 mois de l'année affichée, en 4 lignes de 3.
  protected readonly monthRows = computed(() => {
    const y = Number(this.focused().slice(0, 4));
    const current = todayIso().slice(0, 7);
    const months = MONTHS_SHORT.map((short, i) => {
      const value = `${y}-${pad(i + 1)}`;
      return { value, short, label: `${MONTHS[i]} ${y}`, today: value === current, selected: value === this.value(), disabled: this.outOfRange(value) };
    });
    return [0, 1, 2, 3].map((r) => months.slice(r * 3, r * 3 + 3));
  });

  private onChange: (v: string) => void = () => {};
  private onTouched: () => void = () => {};

  writeValue(v: string | null): void {
    this.value.set(v ?? '');
    this.typed.set(null);
  }
  registerOnChange(fn: (v: string) => void): void {
    this.onChange = fn;
  }
  registerOnTouched(fn: () => void): void {
    this.onTouched = fn;
  }
  setDisabledState(disabled: boolean): void {
    this.disabled.set(disabled);
  }

  protected toggle() {
    if (this.open()) {
      this.close(true);
      return;
    }
    // On ouvre sur la date choisie, sinon aujourd'hui (ramené dans les bornes min / max).
    const start = this.value() ? this.asDate(this.value()) : this.clamp(todayIso());
    this.focused.set(start);
    this.open.set(true);
    this.focusCell();
  }

  protected pick(value: string) {
    if (this.outOfRange(value)) return;
    this.commit(value);
    this.close(true);
  }

  protected pickToday() {
    this.pick(this.mode() === 'month' ? todayIso().slice(0, 7) : todayIso());
  }

  protected clear() {
    this.commit('');
    this.close(true);
  }

  protected move(months: number) {
    this.focused.set(addMonths(this.focused(), this.mode() === 'month' ? months * 12 : months));
  }

  protected typing(event: Event) {
    this.typed.set((event.target as HTMLInputElement).value);
    this.invalid.set(false);
  }

  // On valide la saisie au clavier en quittant le champ ou avec Entrée.
  protected confirmTyped() {
    const t = this.typed();
    this.onTouched();
    if (t === null) return;
    if (t.trim() === '') {
      this.commit('');
      return;
    }
    const parsed = parseFrench(t, this.mode());
    if (parsed && !this.outOfRange(parsed)) {
      this.commit(parsed);
    } else {
      this.invalid.set(true);
    }
  }

  protected fieldKey(event: KeyboardEvent) {
    if (event.key === 'Enter') {
      event.preventDefault();
      this.confirmTyped();
    } else if (event.key === 'ArrowDown' && event.altKey) {
      event.preventDefault();
      this.toggle();
    }
  }

  // Clavier dans le calendrier : flèches, Page préc./suiv. (Maj : année), Début / Fin de semaine, Entrée, Échap.
  protected gridKey(event: KeyboardEvent) {
    const month = this.mode() === 'month';
    const f = this.focused();
    let next: string | null = null;
    switch (event.key) {
      case 'ArrowLeft': next = month ? addMonths(f, -1) : addDays(f, -1); break;
      case 'ArrowRight': next = month ? addMonths(f, 1) : addDays(f, 1); break;
      case 'ArrowUp': next = month ? addMonths(f, -3) : addDays(f, -7); break;
      case 'ArrowDown': next = month ? addMonths(f, 3) : addDays(f, 7); break;
      case 'PageUp': next = addMonths(f, month || event.shiftKey ? -12 : -1); break;
      case 'PageDown': next = addMonths(f, month || event.shiftKey ? 12 : 1); break;
      case 'Home': if (!month) next = addDays(f, -weekday(f)); break;
      case 'End': if (!month) next = addDays(f, 6 - weekday(f)); break;
      case 'Escape': event.preventDefault(); this.close(true); return;
      default: return;
    }
    if (next) {
      event.preventDefault();
      this.focused.set(next);
      this.focusCell();
    }
  }

  protected pointerOutside(event: Event) {
    if (this.open() && !this.host.nativeElement.contains(event.target as Node)) this.close(false);
  }

  protected isFocused(value: string) {
    return this.mode() === 'month' ? value === this.focused().slice(0, 7) : value === this.focused();
  }

  private commit(value: string) {
    this.value.set(value);
    this.typed.set(null);
    this.invalid.set(false);
    this.onChange(value);
    this.onTouched();
  }

  private close(refocus: boolean) {
    this.open.set(false);
    if (refocus) this.host.nativeElement.querySelector<HTMLButtonElement>('button.toggle')?.focus();
  }

  // Après l'affichage, le focus clavier va sur la case de la date « focused ».
  private focusCell() {
    afterNextRender(() => this.host.nativeElement.querySelector<HTMLButtonElement>('.cell[tabindex="0"]')?.focus(), {
      injector: this.injector,
    });
  }

  // Comparer « AAAA-MM-JJ » (ou « AAAA-MM ») comme du texte suffit : l'ordre alphabétique est l'ordre des dates.
  private outOfRange(value: string): boolean {
    const n = value.length;
    const min = this.min()?.slice(0, n);
    const max = this.max()?.slice(0, n);
    return (!!min && value < min) || (!!max && value > max);
  }

  private clamp(date: string): string {
    const min = this.min();
    const max = this.max();
    if (min && date < min) return min;
    if (max && date > max) return max;
    return date;
  }

  // En mode mois, le « focus » reste une date (le 1er) pour réutiliser les mêmes calculs.
  private asDate(value: string): string {
    return value.length === 7 ? `${value}-01` : value;
  }
}
