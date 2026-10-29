package dev.ledgerline.bank;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;

public interface BankStatementLineRepository extends JpaRepository<BankStatementLine, Long> {

	long countByValueDateAndLabelAndAmount(LocalDate valueDate, String label, BigDecimal amount);

	List<BankStatementLine> findByValueDateBetweenOrderByValueDateAscIdAsc(LocalDate from, LocalDate to);

	List<BankStatementLine> findByValueDateLessThanEqualOrderByValueDateAscIdAsc(LocalDate at);

	boolean existsByJournalLineId(Long journalLineId);

	// Verrou : deux pointages en même temps sur la même ligne du relevé s'attendent.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select b from BankStatementLine b where b.id = :id")
	Optional<BankStatementLine> findByIdForUpdate(Long id);

}
