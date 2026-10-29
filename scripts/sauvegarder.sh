#!/bin/sh
# Une sauvegarde de la base, puis le ménage des anciennes. Tourne DANS le conteneur « backup »
# (docker-compose.prod.yml) : une fois au démarrage, puis toutes les 24 h.
# À la main (avant une mise à jour, par exemple) :
#   docker compose -f docker-compose.yml -f docker-compose.prod.yml exec backup sh /scripts/sauvegarder.sh
set -eu

f="/backups/ledgerline-$(date +%Y-%m-%d_%H%M%S).dump"
# Format « custom » (-Fc) : compressé, et pg_restore sait le relire. On écrit d'abord un .tmp :
# un fichier .dump n'existe que si la sauvegarde est allée jusqu'au bout.
pg_dump -Fc -f "$f.tmp"
mv "$f.tmp" "$f"
echo "Sauvegarde faite : $f ($(du -h "$f" | cut -f1))"

# Rétention : on efface les sauvegardes de plus de KEEP_DAYS jours (14 par défaut).
find /backups -name 'ledgerline-*.dump' -mtime +"${KEEP_DAYS:-14}" -print -delete
