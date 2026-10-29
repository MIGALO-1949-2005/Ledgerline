package dev.ledgerline.payroll;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.BusinessRuleException;
import dev.ledgerline.accounting.Bookkeeper;
import dev.ledgerline.payroll.PayrollDtos.EmployeeRequest;
import dev.ledgerline.payroll.PayrollDtos.EmployeeResponse;
import dev.ledgerline.payroll.PayrollDtos.PayslipResponse;
import dev.ledgerline.payroll.PayrollDtos.RunResult;

@Service
@Transactional
public class PayrollService {

	private final EmployeeRepository employees;

	private final JdbcTemplate jdbc;

	private final Bookkeeper bookkeeper;

	private final Clock clock;

	public PayrollService(EmployeeRepository employees, JdbcTemplate jdbc, Bookkeeper bookkeeper, Clock clock) {
		this.employees = employees;
		this.jdbc = jdbc;
		this.bookkeeper = bookkeeper;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public List<EmployeeResponse> employees() {
		return employees.findAllByOrderByNameAsc().stream().map(EmployeeResponse::from).toList();
	}

	public EmployeeResponse create(EmployeeRequest r) {
		return EmployeeResponse.from(employees.save(new Employee(r)));
	}

	// Les bulletins déjà faits ne changent pas : ils gardent ce qui était vrai le jour du calcul.
	public EmployeeResponse update(Long id, EmployeeRequest r) {
		Employee e = employees.findById(id)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Salarié introuvable."));
		e.update(r);
		return EmployeeResponse.from(e);
	}

	// La paie d'un mois : un bulletin par salarié actif, embauché au plus tard le dernier jour du mois, et pas encore
	// payé ce mois-là (relancer ne double rien). Chaque bulletin passe son écriture au dernier jour du mois.
	// shortcut: salaire de base seulement (pas de primes, heures sup., absences ni prorata d'entrée en cours de mois).
	public RunResult run(YearMonth month) {
		if (month.isAfter(YearMonth.now(clock))) {
			throw new BusinessRuleException("On ne paie pas un mois qui n'a pas commencé.");
		}
		jdbc.execute("LOCK TABLE payslip IN EXCLUSIVE MODE"); // deux lancements en même temps : l'un attend l'autre
		LocalDate first = month.atDay(1);
		LocalDate last = month.atEndOfMonth();
		List<PayslipResponse> created = new ArrayList<>();
		int skipped = 0;
		for (Employee e : employees.findAllByOrderByNameAsc()) {
			if (!e.isActive() || e.getHiredOn().isAfter(last)) {
				continue;
			}
			if (Boolean.TRUE.equals(jdbc.queryForObject(
					"SELECT EXISTS (SELECT 1 FROM payslip WHERE employee_id = ? AND period = ?)", Boolean.class, e.getId(),
					Date.valueOf(first)))) {
				skipped++;
				continue;
			}
			Payslip p = Payslip.of(e.getBaseSalary(), e.getDependents());
			Long id = jdbc.queryForObject("""
					INSERT INTO payslip (employee_id, period, employee_name, job_title, cnss_number, dependents, gross, cnss, ipe,
					  amo, professional_expenses, taxable_income, ir_before_family, family_deduction, ir, net, employer_cnss,
					  employer_ipe, employer_amo, family_allowance, training_tax)
					VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""", Long.class, e.getId(),
					Date.valueOf(first), e.getName(), e.getJobTitle(), e.getCnssNumber(), e.getDependents(), p.gross(), p.cnss(),
					p.ipe(), p.amo(), p.professionalExpenses(), p.taxableIncome(), p.irBeforeFamily(), p.familyDeduction(), p.ir(),
					p.net(), p.employerCnss(), p.employerIpe(), p.employerAmo(), p.familyAllowance(), p.trainingTax());
			bookkeeper.payslipBooked(id, last, "Paie %02d/%d – %s".formatted(month.getMonthValue(), month.getYear(), e.getName()), p);
			created.add(payslip(id));
		}
		return new RunResult(created.size(), skipped, created);
	}

	@Transactional(readOnly = true)
	public List<PayslipResponse> payslips(YearMonth month) {
		return jdbc.query(SELECT + " WHERE period = ? ORDER BY employee_name, id", PayrollService::map, Date.valueOf(month.atDay(1)));
	}

	@Transactional(readOnly = true)
	public PayslipResponse payslip(Long id) {
		return jdbc.query(SELECT + " WHERE id = ?", PayrollService::map, id).stream().findFirst()
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Bulletin introuvable."));
	}

	private static final String SELECT = """
			SELECT id, employee_id, period, employee_name, job_title, cnss_number, dependents, gross, cnss, ipe, amo,
			  professional_expenses, taxable_income, ir_before_family, family_deduction, ir, net, employer_cnss, employer_ipe,
			  employer_amo, family_allowance, training_tax
			FROM payslip""";

	private static PayslipResponse map(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
		BigDecimal gross = rs.getBigDecimal("gross");
		BigDecimal employer = rs.getBigDecimal("employer_cnss").add(rs.getBigDecimal("employer_ipe"))
			.add(rs.getBigDecimal("employer_amo")).add(rs.getBigDecimal("family_allowance")).add(rs.getBigDecimal("training_tax"));
		return new PayslipResponse(rs.getLong("id"), rs.getLong("employee_id"), rs.getDate("period").toLocalDate(),
				rs.getString("employee_name"), rs.getString("job_title"), rs.getString("cnss_number"), rs.getInt("dependents"),
				text(rs, "gross"), text(rs, "cnss"), text(rs, "ipe"), text(rs, "amo"), text(rs, "professional_expenses"),
				text(rs, "taxable_income"), text(rs, "ir_before_family"), text(rs, "family_deduction"), text(rs, "ir"),
				text(rs, "net"), text(rs, "employer_cnss"), text(rs, "employer_ipe"), text(rs, "employer_amo"),
				text(rs, "family_allowance"), text(rs, "training_tax"), gross.add(employer).toPlainString());
	}

	private static String text(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
		return rs.getBigDecimal(column).toPlainString();
	}

}
