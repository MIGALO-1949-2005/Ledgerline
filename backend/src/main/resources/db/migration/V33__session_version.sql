-- Numéro de « génération » des sessions : il augmente quand le mot de passe change.
-- Un jeton qui porte un ancien numéro est refusé, même s'il n'a pas encore expiré.
ALTER TABLE app_user ADD COLUMN session_version INT NOT NULL DEFAULT 0;
