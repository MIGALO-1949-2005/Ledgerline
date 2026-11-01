import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Subject, catchError, debounceTime, merge, of, startWith, switchMap } from 'rxjs';
import { Partner, PartnerService, PartnerType } from './partner.service';
import { AuthService } from '../auth/auth.service';
import { EmptyState } from '../empty';
import { Skeleton } from '../skeleton';

// Mêmes règles et mêmes messages que PartnerRequest.java : l'écran prévient, le serveur décide.
const PHONE = /^[+0-9 ()-]{6,30}$/;
const MESSAGES: Record<string, string> = {
  name: 'Le nom est obligatoire.',
  phone: 'Téléphone invalide (chiffres, espaces, + - ( ) seulement).',
  email: 'Email invalide.',
  ice: "L'ICE fait exactement 15 chiffres.",
  taxId: "L'IF ne contient que des chiffres (15 au plus).",
  tradeRegister: 'Le RC fait au plus 50 caractères.',
};

@Component({
  selector: 'app-contacts',
  imports: [Skeleton, EmptyState, ReactiveFormsModule],
  templateUrl: './contacts.html',
  styleUrl: './contacts.css',
})
export class Contacts {
  // Le serveur refuse de toute façon ; ici on évite juste d'afficher un formulaire inutile.
  protected readonly canAdd = inject(AuthService).hasRole('ADMIN', 'COMMERCIAL');
  private readonly service = inject(PartnerService);
  private readonly reload = new Subject<void>();

  protected readonly partners = signal<Partner[] | null>(null);
  protected readonly loadError = signal('');
  protected readonly serverErrors = signal<Record<string, string>>({});
  // Le contact en cours de modification ; null = le formulaire sert à en ajouter un nouveau.
  protected readonly editing = signal<Partner | null>(null);
  protected readonly saved = signal('');

  protected readonly search = new FormControl('', { nonNullable: true });

  protected readonly form = inject(NonNullableFormBuilder).group({
    type: ['CLIENT' as PartnerType, Validators.required],
    name: ['', [Validators.required, Validators.maxLength(200)]],
    city: ['', Validators.maxLength(100)],
    phone: ['', Validators.pattern(PHONE)],
    email: ['', [Validators.email, Validators.maxLength(200)]],
    ice: ['', Validators.pattern(/^\d{15}$/)],
    taxId: ['', Validators.pattern(/^\d{1,15}$/)],
    tradeRegister: ['', Validators.maxLength(50)],
  });

  constructor() {
    // switchMap annule l'ancienne recherche si on tape vite : seule la dernière réponse s'affiche.
    merge(this.search.valueChanges.pipe(debounceTime(300)), this.reload)
      .pipe(
        startWith(null),
        switchMap(() =>
          this.service.search(this.search.value.trim()).pipe(
            catchError(() => {
              this.loadError.set('Impossible de charger les contacts.');
              return of(null);
            }),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((list) => {
        if (list) {
          this.loadError.set('');
          this.partners.set(list);
        }
      });
  }

  protected fieldError(field: keyof typeof this.form.controls): string {
    const control = this.form.controls[field];
    if (control.invalid && control.touched) return MESSAGES[field] ?? 'Valeur invalide.';
    return this.serverErrors()[field] ?? '';
  }

  // Remplit le formulaire avec le contact choisi ; « null » du serveur devient un champ vide.
  protected edit(partner: Partner) {
    this.editing.set(partner);
    this.serverErrors.set({});
    this.saved.set('');
    this.form.reset({
      type: partner.type,
      name: partner.name,
      city: partner.city ?? '',
      phone: partner.phone ?? '',
      email: partner.email ?? '',
      ice: partner.ice ?? '',
      taxId: partner.taxId ?? '',
      tradeRegister: partner.tradeRegister ?? '',
    });
  }

  protected cancelEdit() {
    this.editing.set(null);
    this.serverErrors.set({});
    this.form.reset();
  }

  // Un seul formulaire : POST pour un nouveau contact, PUT pour celui en cours de modification.
  protected save() {
    this.form.markAllAsTouched();
    if (this.form.invalid) return;
    this.serverErrors.set({});
    this.saved.set('');
    const values = this.form.getRawValue();
    const current = this.editing();
    const request = current ? this.service.update(current.id, values) : this.service.create(values);
    request.subscribe({
      next: (partner) => {
        this.saved.set(current ? `Contact « ${partner.name} » modifié.` : `Contact « ${partner.name} » ajouté.`);
        this.editing.set(null);
        this.form.reset();
        this.reload.next();
      },
      error: (e: HttpErrorResponse) =>
        this.serverErrors.set(e.status === 400 && e.error ? e.error : { form: 'Le serveur ne répond pas.' }),
    });
  }
}
