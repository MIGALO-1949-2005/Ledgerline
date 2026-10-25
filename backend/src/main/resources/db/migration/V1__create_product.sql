CREATE TABLE product (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    reference   VARCHAR(50)    NOT NULL UNIQUE,
    name        VARCHAR(200)   NOT NULL,
    unit        VARCHAR(10)    NOT NULL CHECK (unit IN ('M2', 'PIECE')),
    unit_price  NUMERIC(12, 2) NOT NULL CHECK (unit_price >= 0),
    vat_rate    NUMERIC(5, 2)  NOT NULL CHECK (vat_rate >= 0 AND vat_rate <= 100)
);
