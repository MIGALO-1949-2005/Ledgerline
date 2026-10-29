package dev.ledgerline.payroll;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class PayrollDtos {

	private PayrollDtos() {
	}

	public record EmployeeRequest(
			@NotBlank(message = "Le nom est obligatoire.") @Size(max = 150, message = "Le nom fait au plus 150 caractères.") String name,
			@Size(max = 100, message = "Le poste fait au plus 100 caractères.") String jobTitle,
			@Size(max = 20, message = "Le n° CNSS fait au plus 20 caractères.") String cnssNumber,
			@NotNull(message = "La date d'embauche est obligatoire.") LocalDate hiredOn,
			@NotNull(message = "Le salaire de base est obligatoire.")
			@DecimalMin(value = "0", inclusive = false, message = "Le salaire doit être positif.")
			@Digits(integer = 9, fraction = 2, message = "Salaire : 2 décimales au plus.")
			BigDecimal baseSalary,
			@Min(value = 0, message = "Personnes à charge : 0 au moins.") @Max(value = 12, message = "Personnes à charge : 12 au plus.")
			int dependents,
			boolean active) {
	}

	public record EmployeeResponse(Long id, String name, String jobTitle, String cnssNumber, LocalDate hiredOn,
			String baseSalary, int dependents, boolean active) {

		static EmployeeResponse from(Employee e) {
			return new EmployeeResponse(e.getId(), e.getName(), e.getJobTitle(), e.getCnssNumber(), e.getHiredOn(),
					e.getBaseSalary().toPlainString(), e.getDependents(), e.isActive());
		}
	}

	// Un bulletin, avec chaque montant du calcul (en texte, comme partout dans l'API).
	public record PayslipResponse(Long id, Long employeeId, LocalDate period, String employeeName, String jobTitle,
			String cnssNumber, int dependents, String gross, String cnss, String ipe, String amo, String professionalExpenses,
			String taxableIncome, String irBeforeFamily, String familyDeduction, String ir, String net, String employerCnss,
			String employerIpe, String employerAmo, String familyAllowance, String trainingTax, String employerCost,
			LocalDate paidOn, String baseSalary, String absenceDays, String absenceDeduction, String overtimeHours,
			String overtimePay, String bonus) {
	}

	// Les éléments variables d'un salarié pour un mois, à saisir avant la paie.
	public record VariablesRequest(
			@NotNull(message = "Jours d'absence : obligatoire (0 si aucun).")
			@DecimalMin(value = "0", message = "Jours d'absence : 0 au moins.")
			@DecimalMax(value = "26", message = "Jours d'absence : 26 au plus.")
			@Digits(integer = 2, fraction = 1, message = "Jours d'absence : une décimale au plus (ex. 1.5).")
			BigDecimal absenceDays,
			@NotNull(message = "Heures sup. : obligatoire (0 si aucune).")
			@DecimalMin(value = "0", message = "Heures sup. : 0 au moins.")
			@DecimalMax(value = "100", message = "Heures sup. : 100 au plus.")
			@Digits(integer = 3, fraction = 2, message = "Heures sup. : 2 décimales au plus.")
			BigDecimal overtimeHours,
			@NotNull(message = "Prime : obligatoire (0 si aucune).")
			@DecimalMin(value = "0", message = "Prime : 0 au moins.")
			@Digits(integer = 9, fraction = 2, message = "Prime : 2 décimales au plus.")
			BigDecimal bonus) {
	}

	// locked : le bulletin du mois est déjà fait, les éléments ne changent plus.
	public record VariablesResponse(Long employeeId, String employeeName, String baseSalary, String absenceDays,
			String overtimeHours, String bonus, boolean locked) {
	}

	public enum RemittanceKind { CNSS, IR }

	// Le récapitulatif d'un mois : ce qui est dû, ce qui est payé, et avant quand.
	// cnssDue : cotisations salarié + employeur (à verser avant le 10 du mois suivant) ;
	// irDue : IR retenu sur les salaires (à verser avant la fin du mois suivant).
	public record MonthSummary(String period, int payslips, String gross, String net, String netToPay, String cnssDue,
			LocalDate cnssDeadline, LocalDate cnssPaidOn, String irDue, LocalDate irDeadline, LocalDate irPaidOn) {
	}

	public record PayResult(int paid, String amount) {
	}

	// created : les bulletins faits par ce lancement ; skipped : salariés déjà payés ce mois-là.
	public record RunResult(int created, int skipped, List<PayslipResponse> payslips) {
	}

}
