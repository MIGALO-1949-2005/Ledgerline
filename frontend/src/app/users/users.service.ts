import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Role, User } from '../auth/auth.service';

export interface NewUser {
  name: string;
  email: string;
  password: string;
  role: Role;
}

@Injectable({ providedIn: 'root' })
export class UsersService {
  private readonly http = inject(HttpClient);

  users() {
    return this.http.get<User[]>('/api/users');
  }

  create(user: NewUser) {
    return this.http.post<User>('/api/users', user);
  }

  resetPassword(id: number, password: string) {
    return this.http.post<void>(`/api/users/${id}/password`, { password });
  }
}
