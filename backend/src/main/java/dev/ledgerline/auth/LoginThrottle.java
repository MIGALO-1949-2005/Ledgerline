package dev.ledgerline.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

// Contre la force brute (essayer des milliers de mots de passe) : après trop d'échecs récents, on refuse la connexion
// un moment (429), même avec le bon mot de passe. Deux compteurs :
// - par email : 5 échecs en 15 min protègent un compte précis ;
// - par adresse IP : 20 échecs en 15 min empêchent d'essayer un mot de passe sur beaucoup de comptes.
// shortcut: compteurs en mémoire, pour UN serveur ; perdus au redémarrage. Avec plusieurs serveurs : les mettre
// dans la base (ou Redis).
@Component
public class LoginThrottle {

	static final int MAX_PER_EMAIL = 5;

	static final int MAX_PER_IP = 20;

	static final Duration WINDOW = Duration.ofMinutes(15);

	// Au-delà, on fait le ménage des compteurs anciens : la mémoire ne grossit pas sans fin.
	private static final int CLEANUP_ABOVE = 10_000;

	private final Map<String, Deque<Instant>> failures = new ConcurrentHashMap<>();

	private final Clock clock;

	public LoginThrottle(Clock clock) {
		this.clock = clock;
	}

	// À appeler AVANT de vérifier le mot de passe : un compte bloqué ne laisse même plus essayer.
	public void check(String email, String ip) {
		Instant now = clock.instant();
		Instant until = blockedUntil(key("email", email), MAX_PER_EMAIL, now);
		Instant ipUntil = blockedUntil(key("ip", ip), MAX_PER_IP, now);
		if (until == null || (ipUntil != null && ipUntil.isAfter(until))) {
			until = ipUntil;
		}
		if (until != null) {
			long minutes = Math.max(1, (Duration.between(now, until).toSeconds() + 59) / 60); // arrondi au-dessus
			throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
					"Trop d'essais de connexion. Réessaie dans %d minute(s).".formatted(minutes));
		}
	}

	public void failed(String email, String ip) {
		Instant now = clock.instant();
		if (failures.size() > CLEANUP_ABOVE) {
			failures.values().forEach(times -> prune(times, now));
			failures.values().removeIf(Deque::isEmpty);
		}
		for (String k : new String[] { key("email", email), key("ip", ip) }) {
			Deque<Instant> times = failures.computeIfAbsent(k, x -> new ArrayDeque<>());
			synchronized (times) {
				times.addLast(now);
			}
		}
	}

	// Connexion réussie : l'email repart de zéro (l'IP non : elle a peut-être échoué sur d'autres comptes).
	public void succeeded(String email) {
		failures.remove(key("email", email));
	}

	// null : pas bloqué. Sinon : l'instant où le plus ancien des échecs comptés sortira de la fenêtre.
	private Instant blockedUntil(String key, int max, Instant now) {
		Deque<Instant> times = failures.get(key);
		if (times == null) {
			return null;
		}
		synchronized (times) {
			prune(times, now);
			return times.size() >= max ? times.peekFirst().plus(WINDOW) : null;
		}
	}

	private static void prune(Deque<Instant> times, Instant now) {
		synchronized (times) {
			while (!times.isEmpty() && !times.peekFirst().isAfter(now.minus(WINDOW))) {
				times.removeFirst();
			}
		}
	}

	private static String key(String kind, String value) {
		return kind + ":" + value;
	}

}
