// Le thème : « auto » suit l'ordinateur ; « light » ou « dark » est un choix gardé dans ce navigateur.
// public/theme.js l'applique avant l'affichage (pas d'éclair blanc) ; ici, on le change depuis le menu.
export type Theme = 'auto' | 'light' | 'dark';

const KEY = 'll-theme';

export function savedTheme(): Theme {
  try {
    const theme = localStorage.getItem(KEY);
    return theme === 'light' || theme === 'dark' ? theme : 'auto';
  } catch {
    return 'auto'; // stockage bloqué (navigation privée stricte) : on suit l'ordinateur
  }
}

export function applyTheme(theme: Theme) {
  const root = document.documentElement;
  if (theme === 'auto') delete root.dataset['theme'];
  else root.dataset['theme'] = theme;
  try {
    if (theme === 'auto') localStorage.removeItem(KEY);
    else localStorage.setItem(KEY, theme);
  } catch {
    // stockage bloqué : le choix vaut jusqu'au rechargement de la page
  }
}
