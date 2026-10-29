package dev.ledgerline.payroll;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import dev.ledgerline.Company;
import dev.ledgerline.payroll.PayrollDtos.EmployeeRequest;
import dev.ledgerline.payroll.PayrollDtos.EmployeeResponse;
import dev.ledgerline.payroll.PayrollDtos.MonthSummary;
import dev.ledgerline.payroll.PayrollDtos.PayResult;
import dev.ledgerline.payroll.PayrollDtos.RemittanceKind;
import dev.ledgerline.payroll.PayrollDtos.VariablesRequest;
import dev.ledgerline.payroll.PayrollDtos.VariablesResponse;
import dev.ledgerline.payroll.PayrollDtos.PayslipResponse;
import dev.ledgerline.payroll.PayrollDtos.RunResult;
import jakarta.validation.Valid;

// Réservé aux ADMIN (règle dans SecurityConfig) : les salaires sont des données sensibles.
@RestController
public class PayrollController {

	private final PayrollService service;

	private final Company company;

	public PayrollController(PayrollService service, Company company) {
		this.service = service;
		this.company = company;
	}

	@GetMapping("/api/employees")
	public List<EmployeeResponse> employees() {
		return service.employees();
	}

	@PostMapping("/api/employees")
	@ResponseStatus(HttpStatus.CREATED)
	public EmployeeResponse create(@Valid @RequestBody EmployeeRequest request) {
		return service.create(request);
	}

	@PutMapping("/api/employees/{id}")
	public EmployeeResponse update(@PathVariable Long id, @Valid @RequestBody EmployeeRequest request) {
		return service.update(id, request);
	}

	// Ex. POST /api/payroll/runs?period=2026-10 : la paie d'octobre pour tous les salariés actifs.
	@PostMapping("/api/payroll/runs")
	public RunResult run(@RequestParam YearMonth period) {
		return service.run(period);
	}

	@GetMapping("/api/payroll")
	public List<PayslipResponse> payslips(@RequestParam YearMonth period) {
		return service.payslips(period);
	}

	// Ex. POST /api/payroll/pay?period=2026-09&date=2026-10-01 : vire les nets du mois pas encore payés.
	@PostMapping("/api/payroll/pay")
	public PayResult pay(@RequestParam YearMonth period, @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate date) {
		return service.paySalaries(period, date);
	}

	// Ex. POST /api/payroll/remit?period=2026-09&kind=CNSS&date=2026-10-08
	@PostMapping("/api/payroll/remit")
	public PayResult remit(@RequestParam YearMonth period, @RequestParam RemittanceKind kind,
			@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate date) {
		return service.remit(period, kind, date);
	}

	// Éléments variables du mois : ?period=2026-10
	@GetMapping("/api/payroll/variables")
	public List<VariablesResponse> variables(@RequestParam YearMonth period) {
		return service.variables(period);
	}

	@PutMapping("/api/payroll/variables/{employeeId}")
	public VariablesResponse setVariables(@PathVariable Long employeeId, @RequestParam YearMonth period,
			@Valid @RequestBody VariablesRequest request) {
		return service.setVariables(period, employeeId, request);
	}

	@GetMapping("/api/payroll/summary")
	public MonthSummary summary(@RequestParam YearMonth period) {
		return service.summary(period);
	}

	@GetMapping("/api/payroll/{id}")
	public PayslipResponse payslip(@PathVariable Long id) {
		return service.payslip(id);
	}

	@GetMapping("/api/payroll/{id}/pdf")
	public ResponseEntity<byte[]> pdf(@PathVariable Long id) {
		PayslipResponse p = service.payslip(id);
		String name = "bulletin-%s-%d.pdf".formatted(p.period().toString().substring(0, 7), p.employeeId());
		return ResponseEntity.ok()
			.contentType(MediaType.APPLICATION_PDF)
			.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(name).build().toString())
			.body(PayslipPdf.render(company, p));
	}

}
