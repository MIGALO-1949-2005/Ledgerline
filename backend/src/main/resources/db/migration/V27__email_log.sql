-- Journal des e-mails (étape 21) : chaque envoi est noté, même simulé ou raté. C'est la preuve qu'un document est parti.
-- ENVOYE : remis au serveur SMTP ; SIMULE : aucun serveur configuré, rien n'est parti ; ECHEC : le serveur a refusé.
CREATE TABLE email_log (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sent_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    sent_by     VARCHAR(200) NOT NULL,
    recipient   VARCHAR(200) NOT NULL,
    subject     VARCHAR(250) NOT NULL,
    document    VARCHAR(40)  NOT NULL,
    status      VARCHAR(10)  NOT NULL CHECK (status IN ('ENVOYE', 'SIMULE', 'ECHEC')),
    error       VARCHAR(500)
);

CREATE INDEX email_log_sent_at ON email_log (sent_at DESC);
