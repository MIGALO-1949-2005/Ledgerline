import { HttpClient } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService, ROLE_LABEL } from './auth/auth.service';
import { ConfirmDialog } from './confirm/confirm-dialog';
import { Icon } from './icon';
import { Theme, applyTheme, savedTheme } from './theme';

@Component({
  imports: [ConfirmDialog, Icon, RouterLink, RouterLinkActive, RouterOutlet],
  selector: 'app-root',
  styleUrl: './app.css',
  templateUrl: './app.html',
})
export class App {
  protected readonly auth = inject(AuthService);
  // On ne parle de l'API que si elle ne répond pas.
  protected readonly apiDown = signal(false);
  protected readonly roleLabels = ROLE_LABEL;
  protected readonly menuOpen = signal(false);
  protected readonly theme = signal(savedTheme());

  constructor() {
    inject(HttpClient)
      .get<{ message: string }>('/api/hello')
      .subscribe({ error: () => this.apiDown.set(true) });
  }

  protected setTheme(event: Event) {
    const theme = (event.target as HTMLSelectElement).value as Theme;
    this.theme.set(theme);
    applyTheme(theme);
  }
}
