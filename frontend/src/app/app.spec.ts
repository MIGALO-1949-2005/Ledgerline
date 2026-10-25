import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';

describe('App', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  it('shows the message from the API', async () => {
    const fixture = TestBed.createComponent(App);
    http.expectOne('/api/hello').flush({ message: 'Bonjour' });
    await fixture.whenStable();
    expect((fixture.nativeElement as HTMLElement).querySelector('p')?.textContent).toBe('Bonjour');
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
