package dev.ledgerline.audit;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

// Écrit et relit le journal d'audit. Pas d'entité JPA : une table qu'on ne fait qu'ajouter, deux requêtes SQL suffisent.
@Service
public class AuditLog {

	public record AuditEvent(long id, Instant at, String actor, String method, String path, int status) {
	}

	private final JdbcTemplate jdbc;

	private final Clock clock;

	public AuditLog(JdbcTemplate jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	public void record(String actor, String method, String path, int status) {
		jdbc.update("INSERT INTO audit_event (at, actor, method, path, status) VALUES (?, ?, ?, ?, ?)",
				Timestamp.from(Instant.now(clock)), cut(actor, 254), method, cut(path, 300), status);
	}

	// shortcut: les 200 dernières lignes seulement ; pagination et filtres viendront à l'étape 10d.
	public List<AuditEvent> latest() {
		return jdbc.query("SELECT id, at, actor, method, path, status FROM audit_event ORDER BY at DESC, id DESC LIMIT 200",
				(rs, i) -> new AuditEvent(rs.getLong("id"), rs.getTimestamp("at").toInstant(), rs.getString("actor"),
						rs.getString("method"), rs.getString("path"), rs.getInt("status")));
	}

	private static String cut(String s, int max) {
		return s.length() <= max ? s : s.substring(0, max);
	}

}
