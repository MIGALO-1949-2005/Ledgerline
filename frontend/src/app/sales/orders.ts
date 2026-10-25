import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Order, SalesService } from './sales.service';

@Component({
  selector: 'app-orders',
  imports: [DatePipe, RouterLink],
  templateUrl: './orders.html',
  styleUrl: './sales.css',
})
export class Orders {
  protected readonly orders = signal<Order[]>([]);
  protected readonly error = signal('');

  constructor() {
    inject(SalesService)
      .orders()
      .subscribe({
        next: (list) => this.orders.set(list),
        error: () => this.error.set('Impossible de charger les commandes.'),
      });
  }
}
