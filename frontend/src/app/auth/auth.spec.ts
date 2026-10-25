import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, RouterStateSnapshot, UrlTree, provideRouter } from '@angular/router';
import { fakeToken, signInAs } from '../testing';
import { authGuard } from './auth.guard';
import { authInterceptor } from './auth.interceptor';
import { AuthService, isExpired } from './auth.service';

describe('Authentification (écran)', () => {
  afterEach(() => sessionStorage.clear());

  function setup() {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        provideRouter([]),
      ],
    });
    return {
      auth: TestBed.inject(AuthService),
      http: TestBed.inject(HttpClient),
      backend: TestBed.inject(HttpTestingController),
      router: TestBed.inject(Router),
    };
  }

  it('reads the expiry date inside the token', () => {
    expect(isExpired(fakeToken(3600))).toBe(false);
    expect(isExpired(fakeToken(-10))).toBe(true);
    expect(isExpired('pas-un-jeton')).toBe(true);
  });

  it('ignores a saved session whose token has expired', () => {
    sessionStorage.setItem('ledgerline.session', JSON.stringify({ token: fakeToken(-10), user: { role: 'ADMIN' } }));
    expect(setup().auth.user()).toBeNull();
  });

  it('keeps the session after login and forgets it after logout', () => {
    const { auth, backend, router } = setup();
    const navigate = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    const user = { id: 1, name: 'A', email: 'a@ledgerline.example', role: 'COMMERCIAL' };

    auth.login('a@ledgerline.example', 'secret').subscribe();
    backend.expectOne('/api/auth/login').flush({ token: fakeToken(3600), user });
    expect(auth.user()?.role).toBe('COMMERCIAL');
    expect(auth.hasRole('ADMIN', 'COMMERCIAL')).toBe(true);
    expect(auth.hasRole('MAGASINIER')).toBe(false);
    expect(sessionStorage.getItem('ledgerline.session')).not.toBeNull();

    auth.logout();
    expect(auth.user()).toBeNull();
    expect(sessionStorage.getItem('ledgerline.session')).toBeNull();
    expect(navigate).toHaveBeenCalledWith(['/login']);
  });

  it('adds the token to API calls only', () => {
    signInAs('ADMIN');
    const { http, backend } = setup();
    http.get('/api/products').subscribe();
    http.get('https://autre-site.example/data').subscribe();
    expect(backend.expectOne('/api/products').request.headers.get('Authorization')).toMatch(/^Bearer /);
    expect(backend.expectOne('https://autre-site.example/data').request.headers.has('Authorization')).toBe(false);
  });

  it('logs out when the server says the session is no longer valid', () => {
    signInAs('ADMIN');
    const { auth, http, backend, router } = setup();
    vi.spyOn(router, 'navigate').mockResolvedValue(true);
    http.get('/api/products').subscribe({ error: () => {} });
    backend.expectOne('/api/products').flush(null, { status: 401, statusText: 'Unauthorized' });
    expect(auth.user()).toBeNull();
  });

  it('sends visitors who are not logged in to the login page', () => {
    setup();
    const result = TestBed.runInInjectionContext(() =>
      authGuard({} as never, { url: '/contacts' } as RouterStateSnapshot),
    ) as UrlTree;
    expect(result.toString()).toBe('/login?returnUrl=%2Fcontacts');
  });
});
