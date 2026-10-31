import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { AuthService, ROLE_LABEL, Role, User } from '../auth/auth.service';
import { UsersService } from './users.service';

@Component({
  selector: 'app-users',
  imports: [ReactiveFormsModule],
  templateUrl: './users.html',
  styleUrl: '../contacts/contacts.css',
})
export class Users {
  private readonly service = inject(UsersService);

  protected readonly roleLabel = ROLE_LABEL;
  protected readonly roles = Object.keys(ROLE_LABEL) as Role[];
  protected readonly users = signal<User[]>([]);
  protected readonly serverErrors = signal<Record<string, string>>({});
  protected readonly saved = signal('');
  protected readonly showPassword = signal(false);
  protected readonly me = inject(AuthService).user;

  // Réinitialisation : une seule ligne ouverte à la fois.
  protected readonly resetting = signal<User | null>(null);
  protected readonly showResetPassword = signal(false);
  protected readonly resetError = signal('');
  protected readonly resetForm = inject(NonNullableFormBuilder).group({
    password: ['', [Validators.required, Validators.minLength(12), Validators.maxLength(72)]],
  });

  // Mêmes règles que UserRequest.java : l'écran prévient, le serveur décide.
  protected readonly form = inject(NonNullableFormBuilder).group({
    name: ['', [Validators.required, Validators.maxLength(200)]],
    email: ['', [Validators.required, Validators.email, Validators.maxLength(200)]],
    password: ['', [Validators.required, Validators.minLength(12), Validators.maxLength(72)]],
    role: ['COMMERCIAL' as Role],
  });

  private readonly messages: Record<string, string> = {
    name: 'Le nom est obligatoire.',
    email: 'Email invalide.',
    password: 'Le mot de passe fait entre 12 et 72 caractères.',
  };

  constructor() {
    this.load();
  }

  private load() {
    this.service.users().subscribe((list) => this.users.set(list));
  }

  protected fieldError(field: 'name' | 'email' | 'password'): string {
    const control = this.form.controls[field];
    if (control.invalid && control.touched) return this.messages[field];
    return this.serverErrors()[field] ?? '';
  }

  protected create() {
    this.form.markAllAsTouched();
    if (this.form.invalid) return;
    this.serverErrors.set({});
    this.saved.set('');
    const user = this.form.getRawValue();
    this.service.create(user).subscribe({
      next: (created) => {
        // Le mot de passe est effacé tout de suite : il ne reste jamais affiché à l'écran.
        this.form.reset({ name: '', email: '', password: '', role: 'COMMERCIAL' });
        this.saved.set(`Compte créé pour ${created.name}. Donne-lui son mot de passe en main propre, pas par email.`);
        this.load();
      },
      // 409 = email déjà pris ; 400 = un message par champ.
      error: (e: HttpErrorResponse) =>
        this.serverErrors.set(e.status === 409 ? { email: e.error?.message ?? 'Cet email est déjà utilisé.' } : (e.error ?? {})),
    });
  }

  protected openReset(user: User) {
    this.resetForm.reset({ password: '' });
    this.resetError.set('');
    this.saved.set('');
    this.resetting.set(user);
  }

  protected resetPassword() {
    const user = this.resetting();
    if (!user) return;
    if (this.resetForm.invalid) {
      this.resetError.set(this.messages['password']);
      return;
    }
    this.service.resetPassword(user.id, this.resetForm.getRawValue().password).subscribe({
      next: () => {
        this.resetForm.reset({ password: '' });
        this.resetting.set(null);
        this.saved.set(`Mot de passe de ${user.name} changé. Donne-le-lui : il pourra le changer dans Mon compte.`);
      },
      error: (e: HttpErrorResponse) => this.resetError.set(e.error?.password ?? e.error?.message ?? 'Échec de la réinitialisation.'),
    });
  }
}
