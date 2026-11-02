import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';
import { signInAs } from './testing';

describe('App', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  it('shows no alert when the API answers', async () => {
    const fixture = TestBed.createComponent(App);
    http.expectOne('/api/hello').flush({ message: 'Bonjour' });
    await fixture.whenStable();
    expect((fixture.nativeElement as HTMLElement).querySelector('[role="alert"]')).toBeNull();
  });

  // Le menu suit les droits du serveur : on ne montre pas une page qui répondrait 403.
  async function menuFor(role: 'COMMERCIAL' | 'MAGASINIER') {
    signInAs(role);
    const fixture = TestBed.createComponent(App);
    http.expectOne('/api/hello').flush({ message: 'Bonjour' });
    await fixture.whenStable();
    sessionStorage.clear();
    return [...(fixture.nativeElement as HTMLElement).querySelectorAll('nav a')].map((a) => a.textContent?.trim());
  }

  it('shows the commercial the sales, not the purchases', async () => {
    const menu = await menuFor('COMMERCIAL');
    expect(menu).toEqual(expect.arrayContaining(['Devis', 'Factures', 'Chèques et LCN', 'Commandes', 'Stock']));
    expect(menu).not.toContain('Achats');
    expect(menu).not.toContain('Fabrication');
  });

  it('groups the menu, and hides the accounting and admin groups from other roles', async () => {
    signInAs('COMMERCIAL');
    const fixture = TestBed.createComponent(App);
    http.expectOne('/api/hello').flush({ message: 'Bonjour' });
    await fixture.whenStable();
    sessionStorage.clear();
    const titles = [...(fixture.nativeElement as HTMLElement).querySelectorAll('nav h2')].map((h) => h.textContent?.trim());
    expect(titles).toEqual(['Ventes', 'Achats et stock']);
  });

  it('switches to the dark theme from the menu', async () => {
    signInAs('ADMIN');
    const fixture = TestBed.createComponent(App);
    http.expectOne('/api/hello').flush({ message: 'Bonjour' });
    await fixture.whenStable();
    sessionStorage.clear();
    const select = (fixture.nativeElement as HTMLElement).querySelector<HTMLSelectElement>('.theme select')!;
    expect(select.value).toBe('auto');

    select.value = 'dark';
    select.dispatchEvent(new Event('change'));
    expect(document.documentElement.dataset['theme']).toBe('dark');
    expect(localStorage.getItem('ll-theme')).toBe('dark');
    localStorage.clear();
    delete document.documentElement.dataset['theme'];
  });

  it('opens the phone menu with the Menu button and closes it after a link is clicked', async () => {
    signInAs('ADMIN');
    const fixture = TestBed.createComponent(App);
    http.expectOne('/api/hello').flush({ message: 'Bonjour' });
    await fixture.whenStable();
    sessionStorage.clear();
    const el = fixture.nativeElement as HTMLElement;
    const toggle = el.querySelector<HTMLButtonElement>('button[aria-controls="menu"]')!;
    const menu = el.querySelector('#menu')!;
    expect(toggle.getAttribute('aria-expanded')).toBe('false');
    expect(menu.classList).toContain('menu-closed');

    toggle.click();
    await fixture.whenStable();
    expect(toggle.getAttribute('aria-expanded')).toBe('true');
    expect(menu.classList).not.toContain('menu-closed');

    // Un clic sur un lien remonte jusqu'au <nav>, qui referme le menu.
    el.querySelector('nav')!.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    await fixture.whenStable();
    expect(menu.classList).toContain('menu-closed');
  });

  it('shows the warehouse the purchases, not the invoices', async () => {
    const menu = await menuFor('MAGASINIER');
    expect(menu).toEqual(expect.arrayContaining(['Achats', 'Factures fournisseurs', 'Fabrication', 'Commandes', 'Stock']));
    expect(menu).not.toContain('Devis');
    expect(menu).not.toContain('Factures');
  });

  it('shows an error when the API is down', async () => {
    const fixture = TestBed.createComponent(App);
    http.expectOne('/api/hello').flush(null, { status: 500, statusText: 'Error' });
    await fixture.whenStable();
    expect((fixture.nativeElement as HTMLElement).querySelector('p')?.textContent).toBe(
      'Le serveur ne répond pas.',
    );
  });
});
