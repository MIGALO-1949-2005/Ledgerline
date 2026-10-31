import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { signInAs } from '../testing';
import { Users } from './users';

describe('Users', () => {
  let http: HttpTestingController;

  afterEach(() => sessionStorage.clear());

  async function setup() {
    signInAs('ADMIN');
    TestBed.configureTestingModule({
      imports: [Users],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Users);
    const el = fixture.nativeElement as HTMLElement;
    http.expectOne('/api/users').flush([
      { id: 1, name: 'Administrateur', email: 'admin@ledgerline.example', role: 'ADMIN' },
      { id: 2, name: 'Vendeur', email: 'vendeur@ledgerline.example', role: 'COMMERCIAL' },
    ]);
    await fixture.whenStable();
    return { fixture, el };
  }

  function fill(el: HTMLElement, values: Record<string, string>) {
    for (const [name, value] of Object.entries(values)) {
      const input = el.querySelector<HTMLInputElement>(`[formControlName="${name}"]`)!;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      input.dispatchEvent(new Event('blur'));
    }
  }

  it('lists the accounts with their role', async () => {
    const { el } = await setup();
    expect(el.querySelector('tbody')?.textContent).toContain('Administrateur');
    expect(el.querySelector('tbody')?.textContent).toContain('admin@ledgerline.example');
  });

  it('refuses a short password before calling the server', async () => {
    const { fixture, el } = await setup();
    fill(el, { name: 'Test', email: 'test@ledgerline.example', password: 'court' });
    el.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    http.expectNone({ method: 'POST' });
    expect(el.querySelector('#err-password')?.textContent).toContain('12 et 72');
  });

  it('creates an account and clears the password field', async () => {
    const { fixture, el } = await setup();
    fill(el, { name: 'Nouveau', email: 'nouveau@ledgerline.example', password: 'un-long-mot-de-passe' });
    el.querySelector('form')!.dispatchEvent(new Event('submit'));

    const post = http.expectOne({ method: 'POST', url: '/api/users' });
    expect(post.request.body).toEqual({ name: 'Nouveau', email: 'nouveau@ledgerline.example', password: 'un-long-mot-de-passe', role: 'COMMERCIAL' });
    post.flush({ id: 2, name: 'Nouveau', email: 'nouveau@ledgerline.example', role: 'COMMERCIAL' });
    http.expectOne('/api/users').flush([]);
    await fixture.whenStable();
    expect(el.querySelector<HTMLInputElement>('[formControlName="password"]')!.value).toBe('');
    expect(el.querySelector('[role="status"]')?.textContent).toContain('Compte créé pour Nouveau');
  });

  it('shows under the email field when it is already used', async () => {
    const { fixture, el } = await setup();
    fill(el, { name: 'Doublon', email: 'admin@ledgerline.example', password: 'un-long-mot-de-passe' });
    el.querySelector('form')!.dispatchEvent(new Event('submit'));
    http.expectOne({ method: 'POST', url: '/api/users' }).flush({ message: 'Cet email est déjà utilisé.' }, { status: 409, statusText: 'Conflict' });
    await fixture.whenStable();
    expect(el.querySelector('#err-email')?.textContent).toBe('Cet email est déjà utilisé.');
  });

  it('resets the password of another account, never of the connected one', async () => {
    const { fixture, el } = await setup();
    const buttons = [...el.querySelectorAll<HTMLButtonElement>('tbody button')];
    expect(buttons.length).toBe(1); // l'admin connecté (id 1) n'a pas le bouton
    buttons[0].click();
    await fixture.whenStable();

    const form = el.querySelector<HTMLFormElement>('tbody form')!;
    const input = form.querySelector<HTMLInputElement>('[formControlName="password"]')!;
    expect(input.type).toBe('password');
    input.value = 'provisoire-mot-de-passe';
    input.dispatchEvent(new Event('input'));
    form.dispatchEvent(new Event('submit'));

    const post = http.expectOne({ method: 'POST', url: '/api/users/2/password' });
    expect(post.request.body).toEqual({ password: 'provisoire-mot-de-passe' });
    post.flush(null, { status: 204, statusText: 'No Content' });
    await fixture.whenStable();
    expect(el.querySelector('tbody form')).toBeNull();
    expect(el.querySelector('[role="status"]')?.textContent).toContain('Mot de passe de Vendeur changé');
  });
});
