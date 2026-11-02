import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { AuthService } from './auth.service';

@Component({
  selector: 'app-login',
  imports: [ReactiveFormsModule],
  templateUrl: './login.html',
  styleUrl: './login.css',
})
export class Login {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  protected readonly error = signal('');
  protected readonly busy = signal(false);
  protected readonly showPassword = signal(false);
  // Hauteurs (en %) des barres de l'aperçu : une forme qui monte, pas de vraies données.
  protected readonly bars = [38, 52, 45, 63, 58, 74, 68, 90];

  protected readonly form = inject(NonNullableFormBuilder).group({
    email: ['', [Validators.required, Validators.email]],
    password: ['', Validators.required],
  });

  protected submit() {
    if (this.busy()) return;
    if (this.form.invalid) {
      this.error.set('Saisis un email valide et ton mot de passe.');
      return;
    }
    this.busy.set(true);
    this.error.set('');
    const { email, password } = this.form.getRawValue();
    this.auth.login(email, password).subscribe({
      next: () => this.router.navigateByUrl(safeReturnUrl(this.route.snapshot.queryParamMap.get('returnUrl'))),
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        this.form.controls.password.reset();
        this.error.set(
          e.status === 401
            ? 'Email ou mot de passe incorrect.'
            : e.status === 429
              ? (e.error?.message ?? 'Trop d’essais de connexion. Réessaie plus tard.')
              : 'Le serveur ne répond pas.',
        );
      },
    });
  }
}

// Seulement une adresse de notre appli ("/contacts"), jamais un autre site ("//pirate.example").
function safeReturnUrl(url: string | null): string {
  return url && url.startsWith('/') && !url.startsWith('//') ? url : '/';
}
