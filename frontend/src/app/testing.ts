import { Role } from './auth/auth.service';

// Faux JWT pour les tests : seul le contenu (milieu) compte côté écran, la signature n'est jamais vérifiée ici.
export function fakeToken(expiresInSeconds: number): string {
  const payload = btoa(JSON.stringify({ exp: Math.floor(Date.now() / 1000) + expiresInSeconds }));
  return `x.${payload}.y`;
}

// À appeler AVANT de créer le composant : AuthService lit la session au démarrage.
export function signInAs(role: Role) {
  const user = { id: 1, name: 'Test', email: 'test@ledgerline.example', role };
  sessionStorage.setItem('ledgerline.session', JSON.stringify({ token: fakeToken(3600), user }));
}
