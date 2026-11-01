import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { EmptyState } from './empty';

@Component({
  imports: [EmptyState],
  template: `
    <app-empty class="first" icon="package" heading="Aucun produit pour l'instant">Ajoute le premier.</app-empty>
    <app-empty class="good" icon="circle-check" tone="ok" heading="Aucune facture en retard" />
  `,
})
class Host {}

describe('État vide', () => {
  it('shows an icon, what is empty and what to do next', async () => {
    const fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
    const first = (fixture.nativeElement as HTMLElement).querySelector('app-empty.first')!;
    expect(first.querySelector('.heading')!.textContent).toBe("Aucun produit pour l'instant");
    expect(first.querySelector('.hint')!.textContent).toBe('Ajoute le premier.');
    expect(first.querySelector('svg')).not.toBeNull();
    expect(first.hasAttribute('title')).toBe(false); // pas de bulle au survol
  });

  it('marks good news in green, and has no empty hint line', async () => {
    const fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
    const good = (fixture.nativeElement as HTMLElement).querySelector('app-empty.good')!;
    expect(good.querySelector('.mark')!.classList).toContain('ok');
    expect(good.querySelector('.hint')!.textContent).toBe('');
  });
});
