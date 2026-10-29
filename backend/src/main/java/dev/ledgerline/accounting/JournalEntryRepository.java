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

	// Solde d'un compte depuis le début : débit − crédit.
	@Query("select coalesce(sum(l.debit - l.credit), 0) from JournalLine l where l.accountCode = :account")
	BigDecimal balanceOf(String account);

}
