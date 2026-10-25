import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';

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

  latest() {
    return this.http.get<AuditEvent[]>('/api/audit');
  }
}
