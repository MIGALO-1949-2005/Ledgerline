#!/bin/sh
# Remettre la base dans l'état d'une sauvegarde. À lancer SUR LE SERVEUR, dans le dossier du projet :
#   sh scripts/restaurer.sh backups/ledgerline-2026-10-28_030000.dump
# ATTENTION : tout ce qui a été saisi après cette sauvegarde est perdu.
set -eu

fichier="${1:?Donne le fichier de sauvegarde, ex. backups/ledgerline-2026-10-28_030000.dump}"
test -f "$fichier" || { echo "Fichier introuvable : $fichier" >&2; exit 1; }
dc="docker compose -f docker-compose.yml -f docker-compose.prod.yml"

# 1. Arrêter Java : plus personne n'écrit pendant la restauration.
$dc stop backend
# 2. Repartir d'une base vide (--force coupe les connexions restantes).
$dc exec -T db dropdb -U ledgerline --force ledgerline
$dc exec -T db createdb -U ledgerline ledgerline
# 3. Tout recharger en UNE transaction : à la moindre erreur, rien n'est gardé (pas de base à moitié restaurée).
$dc exec -T db pg_restore -U ledgerline -d ledgerline --no-owner --single-transaction --exit-on-error < "$fichier"
# 4. Relancer Java (Flyway vérifie au démarrage que les tables sont bien celles attendues).
$dc start backend
echo "Restauration terminée depuis $fichier"
