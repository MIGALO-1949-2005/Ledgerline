package dev.ledgerline.bank;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface BankStatementLineRepository extends JpaRepository<BankStatementLine, Long> {

	long countByValueDateAndLabelAndAmount(LocalDate valueDate, String label, BigDecimal amount);

	List<BankStatementLine> findByValueDateBetweenOrderByValueDateAscIdAsc(LocalDate from, LocalDate to);

}
