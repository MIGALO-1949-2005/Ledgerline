import { Role } from './auth/auth.service';

// À appeler AVANT de créer le composant : AuthService lit l'utilisateur au démarrage.
// (Le jeton, lui, est dans un cookie HttpOnly géré par le navigateur : rien à simuler côté écran.)
export function signInAs(role: Role) {
  const user = { id: 1, name: 'Test', email: 'test@ledgerline.example', role };
  sessionStorage.setItem('ledgerline.session', JSON.stringify(user));
}
