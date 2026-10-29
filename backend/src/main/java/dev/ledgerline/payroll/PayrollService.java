package dev.ledgerline.payroll;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Function;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.BusinessRuleException;
import dev.ledgerline.accounting.Bookkeeper;
import dev.ledgerline.payroll.PayrollDtos.EmployeeRequest;
import dev.ledgerline.payroll.PayrollDtos.EmployeeResponse;
import dev.ledgerline.payroll.PayrollDtos.MonthSummary;
import dev.ledgerline.payroll.PayrollDtos.PayResult;
import dev.ledgerline.payroll.PayrollDtos.RemittanceKind;
import dev.ledgerline.payroll.PayrollDtos.VariablesRequest;
import dev.ledgerline.payroll.PayrollDtos.VariablesResponse;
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
		if (!remittedOn(month, RemittanceKind.CNSS).isEmpty() || !remittedOn(month, RemittanceKind.IR).isEmpty()) {
			throw new BusinessRuleException("Les charges de %s sont déjà versées : plus de nouveau bulletin pour ce mois."
				.formatted(label(month)));
		}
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
			BigDecimal[] v = variables(e.getId(), first); // absences, heures sup., prime (0 si rien de saisi)
			Payslip p = Payslip.of(e.getBaseSalary(), v[0], v[1], v[2], e.getDependents());
			Long id = jdbc.queryForObject("""
					INSERT INTO payslip (employee_id, period, employee_name, job_title, cnss_number, dependents, gross, cnss, ipe,
					  amo, professional_expenses, taxable_income, ir_before_family, family_deduction, ir, net, employer_cnss,
					  employer_ipe, employer_amo, family_allowance, training_tax, base_salary, absence_days, absence_deduction,
					  overtime_hours, overtime_pay, bonus)
					VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""",
					Long.class, e.getId(), Date.valueOf(first), e.getName(), e.getJobTitle(), e.getCnssNumber(), e.getDependents(),
					p.gross(), p.cnss(), p.ipe(), p.amo(), p.professionalExpenses(), p.taxableIncome(), p.irBeforeFamily(),
					p.familyDeduction(), p.ir(), p.net(), p.employerCnss(), p.employerIpe(), p.employerAmo(), p.familyAllowance(),
					p.trainingTax(), p.baseSalary(), v[0], p.absenceDeduction(), v[1], p.overtimePay(), p.bonus());
			bookkeeper.payslipBooked(id, last, "Paie %s – %s".formatted(label(month), e.getName()), p);
			created.add(payslip(id));
		}
		return new RunResult(created.size(), skipped, created);
	}

	// Les éléments variables du mois, pour chaque salarié actif (0 si rien de saisi) et ceux déjà payés ce mois-là.
	@Transactional(readOnly = true)
	public List<VariablesResponse> variables(YearMonth month) {
		Date first = Date.valueOf(month.atDay(1));
		return jdbc.query("""
				SELECT e.id, e.name, e.base_salary,
				       coalesce(v.absence_days, 0) AS absence_days, coalesce(v.overtime_hours, 0) AS overtime_hours,
				       coalesce(v.bonus, 0) AS bonus,
				       EXISTS (SELECT 1 FROM payslip p WHERE p.employee_id = e.id AND p.period = ?) AS locked
				FROM employee e LEFT JOIN payroll_variable v ON v.employee_id = e.id AND v.period = ?
				WHERE e.active OR EXISTS (SELECT 1 FROM payslip p WHERE p.employee_id = e.id AND p.period = ?)
				ORDER BY e.name, e.id""", (rs, i) -> new VariablesResponse(rs.getLong("id"), rs.getString("name"),
				rs.getBigDecimal("base_salary").toPlainString(), rs.getBigDecimal("absence_days").stripTrailingZeros().toPlainString(),
				rs.getBigDecimal("overtime_hours").stripTrailingZeros().toPlainString(), rs.getBigDecimal("bonus").setScale(2).toPlainString(),
				rs.getBoolean("locked")), first, first, first);
	}

	// Saisir (ou corriger) les éléments variables d'un salarié pour un mois, tant que son bulletin n'est pas fait.
	public VariablesResponse setVariables(YearMonth month, Long employeeId, VariablesRequest r) {
		if (!employees.existsById(employeeId)) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Salarié introuvable.");
		}
		Date first = Date.valueOf(month.atDay(1));
		jdbc.execute("LOCK TABLE payslip IN EXCLUSIVE MODE"); // pas pendant qu'une paie de ce mois se calcule
		if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM payslip WHERE employee_id = ? AND period = ?)",
				Boolean.class, employeeId, first))) {
			throw new BusinessRuleException("Le bulletin de %s est déjà fait : ses éléments ne changent plus.".formatted(label(month)));
		}
		jdbc.update("""
				INSERT INTO payroll_variable (employee_id, period, absence_days, overtime_hours, bonus) VALUES (?, ?, ?, ?, ?)
				ON CONFLICT (employee_id, period) DO UPDATE
				SET absence_days = excluded.absence_days, overtime_hours = excluded.overtime_hours, bonus = excluded.bonus""",
				employeeId, first, r.absenceDays(), r.overtimeHours(), r.bonus());
		return variables(month).stream().filter(v -> v.employeeId().equals(employeeId)).findFirst().orElseThrow();
	}

	private BigDecimal[] variables(Long employeeId, LocalDate first) {
		return jdbc.query("SELECT absence_days, overtime_hours, bonus FROM payroll_variable WHERE employee_id = ? AND period = ?",
				(rs, i) -> new BigDecimal[] { rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3) }, employeeId,
				Date.valueOf(first)).stream().findFirst()
			.orElse(new BigDecimal[] { BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO });
	}

	// Virer le net de chaque bulletin du mois pas encore payé (4432 → banque), au jour donné.
	public PayResult paySalaries(YearMonth month, LocalDate day) {
		checkPaymentDay(month, day);
		jdbc.execute("LOCK TABLE payslip IN EXCLUSIVE MODE");
		List<PayslipResponse> unpaid = payslips(month).stream().filter(p -> p.paidOn() == null).toList();
		if (unpaid.isEmpty()) {
			throw new BusinessRuleException("Aucun salaire à payer pour %s.".formatted(label(month)));
		}
		BigDecimal total = BigDecimal.ZERO.setScale(2);
		for (PayslipResponse p : unpaid) {
			BigDecimal net = new BigDecimal(p.net());
			jdbc.update("UPDATE payslip SET paid_on = ? WHERE id = ?", Date.valueOf(day), p.id());
			bookkeeper.salaryPaid(p.id(), day, "Salaire %s – %s".formatted(label(month), p.employeeName()), net);
			total = total.add(net);
		}
		return new PayResult(unpaid.size(), total.toPlainString());
	}

	// Verser en une fois ce que le mois doit à la CNSS ou à l'État. Une seule fois par mois et par organisme.
	public PayResult remit(YearMonth month, RemittanceKind kind, LocalDate day) {
		checkPaymentDay(month, day);
		jdbc.execute("LOCK TABLE payslip IN EXCLUSIVE MODE");
		List<PayslipResponse> slips = payslips(month);
		if (slips.isEmpty()) {
			throw new BusinessRuleException("Pas de bulletin pour %s : rien à verser.".formatted(label(month)));
		}
		if (!remittedOn(month, kind).isEmpty()) {
			throw new BusinessRuleException("%s de %s déjà versé(e).".formatted(kind == RemittanceKind.CNSS ? "La CNSS" : "L'IR",
					label(month)));
		}
		BigDecimal amount = kind == RemittanceKind.CNSS ? cnssDue(slips) : sum(slips, PayslipResponse::ir);
		Long id = jdbc.queryForObject(
				"INSERT INTO payroll_remittance (period, kind, amount, paid_on) VALUES (?, ?, ?, ?) RETURNING id", Long.class,
				Date.valueOf(month.atDay(1)), kind.name(), amount, Date.valueOf(day));
		bookkeeper.payrollRemitted(id, kind == RemittanceKind.CNSS, day,
				(kind == RemittanceKind.CNSS ? "Versement CNSS " : "Versement IR salaires ") + label(month), amount);
		return new PayResult(slips.size(), amount.toPlainString());
	}

	@Transactional(readOnly = true)
	public MonthSummary summary(YearMonth month) {
		List<PayslipResponse> slips = payslips(month);
		BigDecimal net = sum(slips, PayslipResponse::net);
		BigDecimal paid = sum(slips.stream().filter(p -> p.paidOn() != null).toList(), PayslipResponse::net);
		YearMonth next = month.plusMonths(1);
		return new MonthSummary(month.toString(), slips.size(), sum(slips, PayslipResponse::gross).toPlainString(),
				net.toPlainString(), net.subtract(paid).toPlainString(), cnssDue(slips).toPlainString(), next.atDay(10),
				remittedOn(month, RemittanceKind.CNSS).stream().findFirst().orElse(null),
				sum(slips, PayslipResponse::ir).toPlainString(), next.atEndOfMonth(),
				remittedOn(month, RemittanceKind.IR).stream().findFirst().orElse(null));
	}

	// Un paiement se date entre le 1er du mois payé et aujourd'hui.
	private void checkPaymentDay(YearMonth month, LocalDate day) {
		if (day.isBefore(month.atDay(1)) || day.isAfter(LocalDate.now(clock))) {
			throw new BusinessRuleException("La date de paiement doit être entre le %s et aujourd'hui."
				.formatted(month.atDay(1).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))));
		}
	}

	private List<LocalDate> remittedOn(YearMonth month, RemittanceKind kind) {
		return jdbc.query("SELECT paid_on FROM payroll_remittance WHERE period = ? AND kind = ?",
				(rs, i) -> rs.getDate(1).toLocalDate(), Date.valueOf(month.atDay(1)), kind.name());
	}

	// Ce que la CNSS reçoit : la part retenue au salarié et celle de l'employeur.
	private static BigDecimal cnssDue(List<PayslipResponse> slips) {
		return sum(slips, PayslipResponse::cnss).add(sum(slips, PayslipResponse::ipe)).add(sum(slips, PayslipResponse::amo))
			.add(sum(slips, PayslipResponse::employerCnss)).add(sum(slips, PayslipResponse::employerIpe))
			.add(sum(slips, PayslipResponse::employerAmo)).add(sum(slips, PayslipResponse::familyAllowance))
			.add(sum(slips, PayslipResponse::trainingTax));
	}

	private static BigDecimal sum(List<PayslipResponse> slips, Function<PayslipResponse, String> amount) {
		return slips.stream().map(p -> new BigDecimal(amount.apply(p))).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
	}

	private static String label(YearMonth month) {
		return "%02d/%d".formatted(month.getMonthValue(), month.getYear());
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
			  employer_amo, family_allowance, training_tax, paid_on, base_salary, absence_days, absence_deduction, overtime_hours,
			  overtime_pay, bonus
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
				text(rs, "family_allowance"), text(rs, "training_tax"), gross.add(employer).toPlainString(),
				rs.getDate("paid_on") == null ? null : rs.getDate("paid_on").toLocalDate(), text(rs, "base_salary"),
				rs.getBigDecimal("absence_days").stripTrailingZeros().toPlainString(), text(rs, "absence_deduction"),
				rs.getBigDecimal("overtime_hours").stripTrailingZeros().toPlainString(), text(rs, "overtime_pay"), text(rs, "bonus"));
	}

	private static String text(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
		return rs.getBigDecimal(column).toPlainString();
	}

}
