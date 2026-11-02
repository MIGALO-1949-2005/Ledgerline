import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { Login } from './login';

describe('Login', () => {
  afterEach(() => sessionStorage.clear());

  async function setup(returnUrl: string | null) {
    TestBed.configureTestingModule({
      imports: [Login],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap(returnUrl ? { returnUrl } : {}) } } },
      ],
    });
    const fixture = TestBed.createComponent(Login);
    const el = fixture.nativeElement as HTMLElement;
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    await fixture.whenStable();
    return { fixture, el, navigate, http: TestBed.inject(HttpTestingController) };
  }

  function fillAndSubmit(el: HTMLElement) {
    for (const [name, value] of [['email', 'a@ledgerline.example'], ['password', 'secret']]) {
      const input = el.querySelector<HTMLInputElement>(`[formControlName="${name}"]`)!;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    }
    el.querySelector('form')!.dispatchEvent(new Event('submit'));
  }

  it('hides the decorative preview from screen readers and says who resets a forgotten password', async () => {
    const { el } = await setup(null);
    expect(el.querySelector('.preview')?.getAttribute('aria-hidden')).toBe('true');
    expect(el.querySelectorAll('.preview .bars span')).toHaveLength(8);
    expect(el.textContent).toContain("Mot de passe oublié ? L'administrateur peut le réinitialiser.");
  });

  it('hides the password until the checkbox is ticked, then hides it again', async () => {
    const { fixture, el } = await setup(null);
    const password = el.querySelector<HTMLInputElement>('[formControlName="password"]')!;
    const show = el.querySelector<HTMLInputElement>('input[type="checkbox"]')!;
    expect(password.type).toBe('password');
    show.click();
    await fixture.whenStable();
    expect(password.type).toBe('text');
    show.click();
    await fixture.whenStable();
    expect(password.type).toBe('password');
  });

  it('shows one message for a wrong email or password', async () => {
    const { fixture, el, http } = await setup(null);
    fillAndSubmit(el);
    http.expectOne('/api/auth/login').flush(null, { status: 401, statusText: 'Unauthorized' });
    await fixture.whenStable();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('Email ou mot de passe incorrect.');
  });

  it('shows the server message when there were too many attempts', async () => {
    const { fixture, el, http } = await setup(null);
    fillAndSubmit(el);
    http.expectOne('/api/auth/login').flush(
      { message: "Trop d'essais de connexion. Réessaie dans 12 minute(s)." },
      { status: 429, statusText: 'Too Many Requests' },
    );
    await fixture.whenStable();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('Réessaie dans 12 minute(s).');
  });

  it('goes back to the page asked before login', async () => {
    const { el, http, navigate } = await setup('/contacts');
    fillAndSubmit(el);
    http.expectOne('/api/auth/login').flush({ user: { id: 1, name: 'A', email: 'a', role: 'ADMIN' } });
    expect(navigate).toHaveBeenCalledWith('/contacts');
  });

  it('never redirects to another website', async () => {
    const { el, http, navigate } = await setup('//pirate.example');
    fillAndSubmit(el);
    http.expectOne('/api/auth/login').flush({ user: { id: 1, name: 'A', email: 'a', role: 'ADMIN' } });
    expect(navigate).toHaveBeenCalledWith('/');
  });
});
