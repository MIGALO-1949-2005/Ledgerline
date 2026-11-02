import { applyTheme, savedTheme } from './theme';

describe('theme', () => {
  afterEach(() => applyTheme('auto'));

  it('follows the computer until a theme is chosen', () => {
    expect(savedTheme()).toBe('auto');
    expect(document.documentElement.dataset['theme']).toBeUndefined();
  });

  it('remembers Sombre and marks the page, then forgets it with Automatique', () => {
    applyTheme('dark');
    expect(document.documentElement.dataset['theme']).toBe('dark');
    expect(savedTheme()).toBe('dark');

    applyTheme('auto');
    expect(document.documentElement.dataset['theme']).toBeUndefined();
    expect(localStorage.getItem('ll-theme')).toBeNull();
  });

  it('ignores an unknown saved value', () => {
    localStorage.setItem('ll-theme', 'violet');
    expect(savedTheme()).toBe('auto');
  });
});
