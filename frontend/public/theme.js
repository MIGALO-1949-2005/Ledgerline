// Avant l'affichage : le thème choisi dans le menu (Clair ou Sombre), sinon celui de l'ordinateur.
// Un fichier à part, car la politique de sécurité (CSP) interdit les scripts écrits dans le HTML.
// Même clé que src/app/theme.ts.
try {
  var theme = localStorage.getItem('ll-theme');
  if (theme === 'light' || theme === 'dark') document.documentElement.dataset.theme = theme;
} catch (e) {}
