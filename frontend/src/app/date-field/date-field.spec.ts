import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { DateField, formatFrench, parseFrench } from './date-field';

@Component({
  imports: [DateField, ReactiveFormsModule],
  template: `
    <label>Payé le <app-date-field [formControl]="paidOn" min="2026-11-03" max="2026-11-20" /></label>
    <app-date-field class="month" mode="month" [(value)]="month" />
  `,
})
class Host {
  readonly paidOn = new FormControl('2026-11-10', { nonNullable: true });
  readonly month = signal('2026-10');
}

describe('Calendrier maison', () => {
  async function setup() {
    TestBed.configureTestingModule({ imports: [Host] });
    const fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;
    return { fixture, el, host: fixture.componentInstance };
  }

  const open = async (fixture: { whenStable(): Promise<unknown> }, root: Element) => {
    root.querySelector<HTMLButtonElement>('button.toggle')!.click();
    await fixture.whenStable();
  };

  it('reads and writes French dates, and refuses impossible ones', () => {
    expect(parseFrench('05/11/2026', 'date')).toBe('2026-11-05');
    expect(parseFrench('5.11.2026', 'date')).toBe('2026-11-05');
    expect(parseFrench('29/02/2026', 'date')).toBeNull(); // 2026 n'est pas bissextile
    expect(parseFrench('11/2026', 'month')).toBe('2026-11');
    expect(parseFrench('13/2026', 'month')).toBeNull();
    expect(formatFrench('2026-11-05', 'date')).toBe('05/11/2026');
    expect(formatFrench('2026-11', 'month')).toBe('11/2026');
  });

  it('shows the form value in French and opens a French calendar starting on Monday', async () => {
    const { fixture, el } = await setup();
    const field = el.querySelector('label app-date-field')!;
    expect(field.querySelector<HTMLInputElement>('input[type="text"]')!.value).toBe('10/11/2026');
    await open(fixture, field);
    expect(field.querySelector('.title')!.textContent).toContain('novembre 2026');
    expect([...field.querySelectorAll('.weekdays span')].map((s) => s.textContent!.trim())).toEqual(['lu', 'ma', 'me', 'je', 've', 'sa', 'di']);
    // Le 1er novembre 2026 est un dimanche : la grille commence le lundi 26 octobre (grisé).
    const cells = [...field.querySelectorAll<HTMLButtonElement>('.days .cell')];
    expect(cells[0].getAttribute('aria-label')).toBe('lundi 26 octobre 2026');
    expect(cells[0].classList).toContain('outside');
    expect(field.querySelector('.cell.selected')!.getAttribute('aria-label')).toBe('mardi 10 novembre 2026');
  });

  it('picks a day with a click, updates the form and closes', async () => {
    const { fixture, el, host } = await setup();
    const field = el.querySelector('label app-date-field')!;
    await open(fixture, field);
    field.querySelector<HTMLButtonElement>('[aria-label="jeudi 12 novembre 2026"]')!.click();
    await fixture.whenStable();
    expect(host.paidOn.value).toBe('2026-11-12');
    expect(field.querySelector('.pop')).toBeNull();
    expect(field.querySelector<HTMLInputElement>('input[type="text"]')!.value).toBe('12/11/2026');
  });

  it('cannot pick a day outside min / max', async () => {
    const { fixture, el, host } = await setup();
    const field = el.querySelector('label app-date-field')!;
    await open(fixture, field);
    const before = field.querySelector<HTMLButtonElement>('[aria-label="lundi 2 novembre 2026"]')!;
    expect(before.getAttribute('aria-disabled')).toBe('true');
    before.click();
    await fixture.whenStable();
    expect(host.paidOn.value).toBe('2026-11-10');
  });

  it('works with the keyboard: arrows move, Enter picks, Escape closes', async () => {
    const { fixture, el, host } = await setup();
    const field = el.querySelector('label app-date-field')!;
    await open(fixture, field);
    const key = async (k: string) => {
      field.querySelector('.pop')!.dispatchEvent(new KeyboardEvent('keydown', { key: k, bubbles: true }));
      await fixture.whenStable();
    };
    await key('ArrowRight'); // 11
    await key('ArrowDown'); // 18
    expect(field.querySelector('.cell[tabindex="0"]')!.getAttribute('aria-label')).toBe('mercredi 18 novembre 2026');
    field.querySelector<HTMLButtonElement>('.cell[tabindex="0"]')!.click(); // Entrée sur un bouton = clic
    await fixture.whenStable();
    expect(host.paidOn.value).toBe('2026-11-18');

    await open(fixture, field);
    await key('Escape');
    expect(field.querySelector('.pop')).toBeNull();
  });

  it('accepts a typed date, and flags a wrong one without changing the value', async () => {
    const { fixture, el, host } = await setup();
    const input = el.querySelector<HTMLInputElement>('label app-date-field input[type="text"]')!;
    input.value = '15/11/2026';
    input.dispatchEvent(new Event('input'));
    input.dispatchEvent(new Event('blur'));
    await fixture.whenStable();
    expect(host.paidOn.value).toBe('2026-11-15');

    input.value = '31/11/2026';
    input.dispatchEvent(new Event('input'));
    input.dispatchEvent(new Event('blur'));
    await fixture.whenStable();
    expect(host.paidOn.value).toBe('2026-11-15');
    expect(el.querySelector('label .error-text')!.textContent).toContain('jj/mm/aaaa');
  });

  it('in month mode, shows the 12 months of the year and updates the bound value', async () => {
    const { fixture, el, host } = await setup();
    const field = el.querySelector('app-date-field.month')!;
    expect(field.querySelector<HTMLInputElement>('input[type="text"]')!.value).toBe('10/2026');
    await open(fixture, field);
    expect(field.querySelector('.title')!.textContent!.trim()).toBe('2026');
    expect(field.querySelectorAll('.months .cell')).toHaveLength(12);
    field.querySelector<HTMLButtonElement>('[aria-label="septembre 2026"]')!.click();
    await fixture.whenStable();
    expect(host.month()).toBe('2026-09');
  });
});
