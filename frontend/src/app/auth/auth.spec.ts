import { HttpClient, provideHttpClient, withInterceptors, withXsrfConfiguration } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, RouterStateSnapshot, UrlTree, provideRouter } from '@angular/router';
import { signInAs } from '../testing';
import { authGuard } from './auth.guard';
import { authInterceptor } from './auth.interceptor';
import { AuthService } from './auth.service';

describe('Authentification (écran)', () => {
  afterEach(() => {
    sessionStorage.clear();
    document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/';
  });

  function setup() {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(
          withInterceptors([authInterceptor]),
          withXsrfConfiguration({ cookieName: 'XSRF-TOKEN', headerName: 'X-XSRF-TOKEN' }),
        ),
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

  it('keeps only the user (never a token) after login', () => {
    const { auth, backend } = setup();
    const user = { id: 1, name: 'A', email: 'a@ledgerline.example', role: 'COMMERCIAL' };

    auth.login('a@ledgerline.example', 'secret').subscribe();
    backend.expectOne('/api/auth/login').flush({ user });
    expect(auth.user()?.role).toBe('COMMERCIAL');
    expect(auth.hasRole('ADMIN', 'COMMERCIAL')).toBe(true);
    expect(auth.hasRole('MAGASINIER')).toBe(false);
    expect(JSON.parse(sessionStorage.getItem('ledgerline.session')!)).toEqual(user);
  });

  it('asks the server to clear the cookie at logout', () => {
    signInAs('ADMIN');
    const { auth, backend, router } = setup();
    const navigate = vi.spyOn(router, 'navigate').mockResolvedValue(true);

    auth.logout();
    backend.expectOne({ method: 'POST', url: '/api/auth/logout' }).flush(null, { status: 204, statusText: 'No Content' });
    expect(auth.user()).toBeNull();
    expect(sessionStorage.getItem('ledgerline.session')).toBeNull();
    expect(navigate).toHaveBeenCalledWith(['/login']);
  });

  it('never adds an Authorization header: the browser sends the cookie', () => {
    signInAs('ADMIN');
    const { http, backend } = setup();
    http.get('/api/products').subscribe();
    expect(backend.expectOne('/api/products').request.headers.has('Authorization')).toBe(false);
  });

  it('copies the XSRF-TOKEN cookie into the X-XSRF-TOKEN header on writes', () => {
    signInAs('ADMIN');
    document.cookie = 'XSRF-TOKEN=jeton-csrf-de-test; path=/';
    const { http, backend } = setup();
    http.post('/api/partners', {}).subscribe();
    http.get('/api/partners').subscribe();
    expect(backend.expectOne({ method: 'POST', url: '/api/partners' }).request.headers.get('X-XSRF-TOKEN')).toBe('jeton-csrf-de-test');
    expect(backend.expectOne({ method: 'GET', url: '/api/partners' }).request.headers.has('X-XSRF-TOKEN')).toBe(false);
  });

  it('goes back to login when the server says the session is over', () => {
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
