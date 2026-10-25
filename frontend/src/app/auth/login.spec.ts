import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { fakeToken } from '../testing';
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

  it('shows one message for a wrong email or password', async () => {
    const { fixture, el, http } = await setup(null);
    fillAndSubmit(el);
    http.expectOne('/api/auth/login').flush(null, { status: 401, statusText: 'Unauthorized' });
    await fixture.whenStable();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('Email ou mot de passe incorrect.');
  });

  it('goes back to the page asked before login', async () => {
    const { el, http, navigate } = await setup('/contacts');
    fillAndSubmit(el);
    http.expectOne('/api/auth/login').flush({ token: fakeToken(3600), user: { id: 1, name: 'A', email: 'a', role: 'ADMIN' } });
    expect(navigate).toHaveBeenCalledWith('/contacts');
  });

  it('never redirects to another website', async () => {
    const { el, http, navigate } = await setup('//pirate.example');
    fillAndSubmit(el);
    http.expectOne('/api/auth/login').flush({ token: fakeToken(3600), user: { id: 1, name: 'A', email: 'a', role: 'ADMIN' } });
    expect(navigate).toHaveBeenCalledWith('/products');
  });
});
