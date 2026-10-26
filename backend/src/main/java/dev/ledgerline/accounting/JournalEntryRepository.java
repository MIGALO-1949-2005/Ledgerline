package dev.ledgerline.accounting;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import dev.ledgerline.accounting.JournalEntry.Journal;
import dev.ledgerline.accounting.JournalEntry.SourceType;

public interface JournalEntryRepository extends JpaRepository<JournalEntry, Long> {

	boolean existsBySourceTypeAndSourceId(SourceType sourceType, Long sourceId);

	List<JournalEntry> findByEntryDateBetweenOrderByEntryDateAscIdAsc(LocalDate from, LocalDate to);

	List<JournalEntry> findByJournalAndEntryDateBetweenOrderByEntryDateAscIdAsc(Journal journal, LocalDate from, LocalDate to);

}
