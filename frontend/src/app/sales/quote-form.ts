import { Component, computed, inject, input, output, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Partner, PartnerService } from '../contacts/partner.service';
import { Product, ProductService } from '../products/product.service';
import { NewQuote } from './sales.service';

const QUANTITY = /^\d+(\.\d{1,3})?$/;

// Le formulaire d'un devis (client + lignes), utilisé pour CRÉER (page Devis) et pour MODIFIER (page détail).
// Il ne parle pas au serveur pour enregistrer : il émet `save` et c'est la page qui décide (POST ou PUT).
@Component({
  selector: 'app-quote-form',
  imports: [ReactiveFormsModule],
  templateUrl: './quote-form.html',
  styleUrl: './sales.css',
})
export class QuoteForm {
  private readonly fb = inject(NonNullableFormBuilder);

  readonly initial = input<NewQuote | null>(null);
  readonly submitLabel = input('Créer le devis');
  readonly save = output<NewQuote>();
  readonly cancel = output<void>();

  protected readonly partners = signal<Partner[]>([]);
  protected readonly clients = computed(() => this.partners().filter((p) => p.type === 'CLIENT'));
  protected readonly products = signal<Product[]>([]);
  protected readonly error = signal('');

  // Un FormArray = une liste de lignes qu'on peut allonger ou raccourcir.
  protected readonly form = this.fb.group({
    partnerId: [0, Validators.min(1)],
    lines: this.fb.array([this.newLine()]),
  });

  constructor() {
    inject(PartnerService).search('').subscribe((list) => this.partners.set(list));
    inject(ProductService).list().subscribe((list) => this.products.set(list));
  }

  // Les inputs sont connus ici (pas encore dans le constructeur) : on remplit le formulaire avec le devis existant.
  ngOnInit() {
    const quote = this.initial();
    if (!quote) return;
    this.form.controls.partnerId.setValue(quote.partnerId);
    this.form.controls.lines.clear();
    for (const l of quote.lines) {
      this.form.controls.lines.push(this.newLine(l.productId, l.quantity));
    }
  }

  private newLine(productId = 0, quantity = '1') {
    return this.fb.group({
      productId: [productId, Validators.min(1)],
      quantity: [quantity, [Validators.required, Validators.pattern(QUANTITY), Validators.min(0.001)]],
    });
  }

  protected addLine() {
    this.form.controls.lines.push(this.newLine());
  }

  protected removeLine(index: number) {
    this.form.controls.lines.removeAt(index);
  }

  protected submit() {
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      this.error.set('Choisis un client, et pour chaque ligne un produit et une quantité positive (3 décimales max).');
      return;
    }
    this.error.set('');
    this.save.emit(this.form.getRawValue());
  }
}
