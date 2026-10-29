package dev.ledgerline.payroll;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

// Fiche salarié (admin seulement : un salaire est une donnée sensible).
@Entity
public class Employee {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private String name;

	private String jobTitle;

	private String cnssNumber;

	private LocalDate hiredOn;

	private BigDecimal baseSalary;

	private int dependents;

	private boolean active = true;

	protected Employee() {
	}

	Employee(PayrollDtos.EmployeeRequest r) {
		update(r);
	}

	void update(PayrollDtos.EmployeeRequest r) {
		this.name = r.name().strip();
		this.jobTitle = blankToNull(r.jobTitle());
		this.cnssNumber = blankToNull(r.cnssNumber());
		this.hiredOn = r.hiredOn();
		this.baseSalary = r.baseSalary().setScale(2);
		this.dependents = r.dependents();
		this.active = r.active();
	}

	private static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s.strip();
	}

	public Long getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public String getJobTitle() {
		return jobTitle;
	}

	public String getCnssNumber() {
		return cnssNumber;
	}

	public LocalDate getHiredOn() {
		return hiredOn;
	}

	public BigDecimal getBaseSalary() {
		return baseSalary;
	}

	public int getDependents() {
		return dependents;
	}

	public boolean isActive() {
		return active;
	}

}
