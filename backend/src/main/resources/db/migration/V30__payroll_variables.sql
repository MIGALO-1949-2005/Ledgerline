-- Éléments variables de paie (étape 25) : absences non payées, heures supplémentaires, prime.
-- Saisis par salarié et par mois AVANT la paie ; ensuite le bulletin garde ses propres copies (figées).
CREATE TABLE payroll_variable (
    employee_id     BIGINT         NOT NULL REFERENCES employee (id),
    period          DATE           NOT NULL CHECK (extract(day FROM period) = 1),
    absence_days    NUMERIC(4, 1)  NOT NULL DEFAULT 0 CHECK (absence_days BETWEEN 0 AND 26),
    overtime_hours  NUMERIC(5, 2)  NOT NULL DEFAULT 0 CHECK (overtime_hours BETWEEN 0 AND 100),
    bonus           NUMERIC(12, 2) NOT NULL DEFAULT 0 CHECK (bonus >= 0),
    PRIMARY KEY (employee_id, period)
);

-- Le bulletin garde le détail de son brut. Les bulletins d'avant : brut = base, sans élément variable.
ALTER TABLE payslip
    ADD COLUMN base_salary        NUMERIC(12, 2),
    ADD COLUMN absence_days       NUMERIC(4, 1)  NOT NULL DEFAULT 0,
    ADD COLUMN absence_deduction  NUMERIC(12, 2) NOT NULL DEFAULT 0,
    ADD COLUMN overtime_hours     NUMERIC(5, 2)  NOT NULL DEFAULT 0,
    ADD COLUMN overtime_pay       NUMERIC(12, 2) NOT NULL DEFAULT 0,
    ADD COLUMN bonus              NUMERIC(12, 2) NOT NULL DEFAULT 0;
UPDATE payslip SET base_salary = gross;
ALTER TABLE payslip ALTER COLUMN base_salary SET NOT NULL;
