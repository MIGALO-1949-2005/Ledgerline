import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Page } from '../pager';

// Une ligne du journal, comme AuditLog.AuditEvent côté Java.
export interface AuditEvent {
  id: number;
  at: string;
  actor: string;
  method: string;
  path: string;
  status: number;
}

@Injectable({ providedIn: 'root' })
export class AuditService {
  private readonly http = inject(HttpClient);

  // « actor » : une partie de l'email (vide = tout le monde). La plus récente d'abord.
  page(actor: string, page: number) {
    let params = new HttpParams().set('page', page);
    if (actor.trim()) params = params.set('actor', actor.trim());
    return this.http.get<Page<AuditEvent>>('/api/audit', { params });
  }
}
