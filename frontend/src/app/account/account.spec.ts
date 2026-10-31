import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { signInAs } from '../testing';
import { Account } from './account';

describe('Account', () => {
  let http: HttpTestingController;

  afterEach(() => sessionStorage.clear());

  async function setup() {
    signInAs('MAGASINIER');
    TestBed.configureTestingModule({ imports: [Account], providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Account);
    await fixture.whenStable();
    return { fixture, el: fixture.nativeElement as HTMLElement };
  }

  function fill(el: HTMLElement, values: Record<string, string>) {
    for (const [name, value] of Object.entries(values)) {
      const input = el.querySelector<HTMLInputElement>(`[formControlName="${name}"]`)!;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    }
  }

  it('shows the three passwords together when the checkbox is ticked', async () => {
    const { fixture, el } = await setup();
    const types = () => [...el.querySelectorAll<HTMLInputElement>('[formControlName]')].map((i) => i.type);
    expect(types()).toEqual(['password', 'password', 'password']);
    el.querySelector<HTMLInputElement>('input[type="checkbox"]')!.click();
    await fixture.whenStable();
    expect(types()).toEqual(['text', 'text', 'text']);
  });

  it('changes the password, then clears the fields', async () => {
    const { fixture, el } = await setup();
    fill(el, { currentPassword: 'ancien-mot-de-passe', newPassword: 'nouveau-mot-de-passe', confirm: 'nouveau-mot-de-passe' });
    el.querySelector('form')!.dispatchEvent(new Event('submit'));

    const post = http.expectOne({ method: 'POST', url: '/api/auth/password' });
    expect(post.request.body).toEqual({ currentPassword: 'ancien-mot-de-passe', newPassword: 'nouveau-mot-de-passe' });
    post.flush(null, { status: 204, statusText: 'No Content' });
    await fixture.whenStable();
    expect(el.querySelector('[role="status"]')?.textContent).toContain('Mot de passe changé');
    expect(el.querySelector<HTMLInputElement>('[formControlName="newPassword"]')!.value).toBe('');
  });

  it('refuses two different new passwords without asking the server', async () => {
    const { fixture, el } = await setup();
    fill(el, { currentPassword: 'ancien-mot-de-passe', newPassword: 'nouveau-mot-de-passe', confirm: 'autre-mot-de-passe-x' });
    el.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    http.expectNone('/api/auth/password');
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('pas identiques');
  });

  it('shows the server message when the current password is wrong', async () => {
    const { fixture, el } = await setup();
    fill(el, { currentPassword: 'faux-mot-de-passe', newPassword: 'nouveau-mot-de-passe', confirm: 'nouveau-mot-de-passe' });
    el.querySelector('form')!.dispatchEvent(new Event('submit'));
    http.expectOne('/api/auth/password').flush({ message: 'Mot de passe actuel incorrect.' }, { status: 400, statusText: 'Bad Request' });
    await fixture.whenStable();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('Mot de passe actuel incorrect.');
  });
});
