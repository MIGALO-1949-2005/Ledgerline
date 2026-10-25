-- Journal d'audit : une ligne par action d'écriture (qui, quoi, quand, accepté ou refusé).
-- On n'y ajoute que des lignes : modifier ou effacer l'historique est interdit par la base elle-même.
CREATE TABLE audit_event (
    id      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    at      TIMESTAMPTZ  NOT NULL,
    actor   VARCHAR(254) NOT NULL,
    method  VARCHAR(10)  NOT NULL,
    path    VARCHAR(300) NOT NULL,
    status  SMALLINT     NOT NULL
);

CREATE INDEX audit_event_at ON audit_event (at DESC);

CREATE FUNCTION audit_event_read_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'Le journal d''audit ne se modifie pas.';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER audit_event_no_change
    BEFORE UPDATE OR DELETE ON audit_event
    FOR EACH ROW EXECUTE FUNCTION audit_event_read_only();
