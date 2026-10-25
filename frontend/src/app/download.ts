// Propose au navigateur d'enregistrer un fichier reçu de l'API (PDF de devis, de facture...).
// On passe par HttpClient (pour envoyer le jeton), puis on crée un lien temporaire vers le fichier en mémoire.
export function saveFile(blob: Blob, filename: string) {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  a.click();
  URL.revokeObjectURL(url);
}
