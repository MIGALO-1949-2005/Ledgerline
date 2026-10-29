package dev.ledgerline.accounting;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import dev.ledgerline.accounting.JournalEntry.Journal;
import dev.ledgerline.accounting.JournalEntry.SourceType;

public interface JournalEntryRepository extends JpaRepository<JournalEntry, Long> {

	boolean existsBySourceTypeAndSourceId(SourceType sourceType, Long sourceId);

	List<JournalEntry> findByEntryDateBetweenOrderByEntryDateAscIdAsc(LocalDate from, LocalDate to);

	List<JournalEntry> findByJournalAndEntryDateBetweenOrderByEntryDateAscIdAsc(Journal journal, LocalDate from, LocalDate to);

	// La dernière année close (null : aucune). Plus aucune écriture n'est possible au 31/12 de cette année ou avant.
	@Query(value = "SELECT max(year) FROM fiscal_year_close", nativeQuery = true)
	Integer lastClosedYear();

	// Solde d'un compte depuis le début : débit − crédit.
	@Query("select coalesce(sum(l.debit - l.credit), 0) from JournalLine l where l.accountCode = :account")
	BigDecimal balanceOf(String account);

}
