import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { AbstractControl, NonNullableFormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { AuthService, ROLE_LABEL } from '../auth/auth.service';

// Les deux nouveaux mots de passe doivent être identiques : une faute de frappe ne doit pas bloquer le compte.
function sameNewPassword(group: AbstractControl): ValidationErrors | null {
  return group.get('newPassword')?.value === group.get('confirm')?.value ? null : { mismatch: true };
}

// Mon compte : qui je suis, et changer mon mot de passe (l'ancien est toujours redemandé).
@Component({
  selector: 'app-account',
  imports: [ReactiveFormsModule],
  templateUrl: './account.html',
  styleUrl: '../contacts/contacts.css',
})
export class Account {
  protected readonly auth = inject(AuthService);
  protected readonly roleLabels = ROLE_LABEL;

  // Mêmes règles que PasswordChangeRequest.java : l'écran prévient, le serveur décide.
  protected readonly form = inject(NonNullableFormBuilder).group(
    {
      currentPassword: ['', Validators.required],
      newPassword: ['', [Validators.required, Validators.minLength(12), Validators.maxLength(72)]],
      confirm: ['', Validators.required],
    },
    { validators: sameNewPassword },
  );
  protected readonly busy = signal(false);
  protected readonly showPasswords = signal(false);
  protected readonly error = signal('');
  protected readonly saved = signal('');

  protected change() {
    if (this.busy()) return;
    this.form.markAllAsTouched();
    if (this.form.controls.newPassword.invalid) {
      this.error.set('Le nouveau mot de passe fait entre 12 et 72 caractères.');
      return;
    }
    if (this.form.invalid) {
      this.error.set(this.form.hasError('mismatch') ? 'Les deux nouveaux mots de passe ne sont pas identiques.' : 'Remplis les trois champs.');
      return;
    }
    const { currentPassword, newPassword } = this.form.getRawValue();
    this.busy.set(true);
    this.error.set('');
    this.saved.set('');
    this.auth.changePassword(currentPassword, newPassword).subscribe({
      next: () => {
        this.busy.set(false);
        // Les mots de passe ne restent jamais affichés à l'écran.
        this.form.reset();
        this.saved.set('Mot de passe changé. Utilise-le à ta prochaine connexion.');
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        const err = e.error ?? {};
        this.error.set(err.message ?? err.newPassword ?? err.currentPassword ?? 'Changement refusé par le serveur.');
      },
    });
  }
}
