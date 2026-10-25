import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Contacts } from './contacts';
import { signInAs } from '../testing';

const ALPHA = { id: 1, type: 'CLIENT', name: 'Client Exemple Alpha', city: 'Ville A', phone: null, email: null };

describe('Contacts', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    signInAs('COMMERCIAL');
    TestBed.configureTestingModule({
      imports: [Contacts],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    vi.useRealTimers();
    sessionStorage.clear();
  });

  async function setup() {
    const fixture = TestBed.createComponent(Contacts);
    const el = fixture.nativeElement as HTMLElement;
    http.expectOne('/api/partners').flush([ALPHA]);
    await fixture.whenStable();
    return { fixture, el };
  }

  function type(el: HTMLElement, selector: string, value: string) {
    const input = el.querySelector<HTMLInputElement>(selector)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    input.dispatchEvent(new Event('blur'));
  }

  it('lists contacts on load', async () => {
    const { el } = await setup();
    expect(el.querySelector('tbody')?.textContent).toContain('Client Exemple Alpha');
  });

  it('searches with the typed text after a short pause', async () => {
    const { fixture, el } = await setup();
    vi.useFakeTimers();
    type(el, 'input[type="search"]', ' alpha ');
    vi.advanceTimersByTime(300);
    http.expectOne((r) => r.url === '/api/partners' && r.params.get('q') === 'alpha').flush([]);
    vi.useRealTimers();
    await fixture.whenStable();
    expect(el.querySelector('tbody')?.textContent).toContain('Aucun contact trouvé.');
  });

  it('blocks the form and shows messages when fields are invalid', async () => {
    const { fixture, el } = await setup();
    type(el, '[formControlName="email"]', 'pas-un-email');
    el.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();

    http.expectNone({ method: 'POST' });
    expect(el.querySelector('#err-name')?.textContent).toBe('Le nom est obligatoire.');
    expect(el.querySelector('#err-email')?.textContent).toBe('Email invalide.');
  });

  it('shows the messages sent back by the server', async () => {
    const { fixture, el } = await setup();
    type(el, '[formControlName="name"]', 'Client Exemple Beta');
    el.querySelector('form')!.dispatchEvent(new Event('submit'));

    http
      .expectOne({ method: 'POST', url: '/api/partners' })
      .flush({ phone: 'Téléphone refusé par le serveur.' }, { status: 400, statusText: 'Bad Request' });
    await fixture.whenStable();
    expect(el.querySelector('#err-phone')?.textContent).toBe('Téléphone refusé par le serveur.');
  });

  it('adds a contact then reloads the list', async () => {
    const { fixture, el } = await setup();
    type(el, '[formControlName="name"]', 'Client Exemple Beta');
    el.querySelector('form')!.dispatchEvent(new Event('submit'));

    const post = http.expectOne({ method: 'POST', url: '/api/partners' });
    expect(post.request.body).toEqual({ type: 'CLIENT', name: 'Client Exemple Beta', city: '', phone: '', email: '' });
    post.flush({ ...ALPHA, id: 2, name: 'Client Exemple Beta' });
    http.expectOne('/api/partners').flush([ALPHA, { ...ALPHA, id: 2, name: 'Client Exemple Beta' }]);
    await fixture.whenStable();
    expect(el.querySelector('tbody')?.textContent).toContain('Client Exemple Beta');
  });
});
