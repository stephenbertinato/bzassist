package dev.bzassist.client.bazaar;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads bazaar claim lines out of Minecraft's {@code logs/latest.log} for recovery after a missed
 * chat event. This class is free of Minecraft and Fabric classes so the exact line handling can be
 * replayed in a headless check.
 *
 * <p>A log line looks like
 * {@code [12:34:56] [Render thread/INFO]: [CHAT] [Bazaar] Claimed ...}. Only claim lines are kept;
 * the matcher is the same one used for live chat. A stable fingerprint per line lets the tracker
 * remember which lines it already applied.</p>
 */
public final class ProfitReplay {
	private static final Pattern TIME = Pattern.compile("^\\[(\\d{2}:\\d{2}:\\d{2})\\]");

	private ProfitReplay() {
	}

	/** One claim line read from a log, with its line number and time of day. */
	public record LogClaim(int line, String raw, LocalTime time, ProfitChat.Claim claim) {
	}

	/**
	 * Every bazaar claim line in {@code log}, in file order. Returns an empty list when the file is
	 * missing or cannot be read.
	 */
	public static List<LogClaim> claims(Path log) {
		return claims(log, message -> {
		});
	}

	/**
	 * Every bazaar claim line in {@code log}, in file order. A read failure is reported to
	 * {@code onError} so a locked file is not mistaken for an empty log.
	 */
	public static List<LogClaim> claims(Path log, Consumer<String> onError) {
		if (log == null || !Files.isRegularFile(log)) {
			return List.of();
		}

		List<LogClaim> claims = new ArrayList<>();

		try {
			List<String> lines = Files.readAllLines(log, StandardCharsets.UTF_8);

			for (int index = 0; index < lines.size(); index++) {
				String line = lines.get(index);

				if (line == null || line.isBlank()) {
					continue;
				}

				ProfitChat.Event event = ProfitChat.parse(line);

				if (event instanceof ProfitChat.Claim claim) {
					claims.add(new LogClaim(index + 1, line, time(line), claim));
				}
			}
		} catch (IOException | RuntimeException exception) {
			onError.accept(exception.toString());
			return List.of();
		}

		return claims;
	}

	/**
	 * The log's session start. The creation time stays fixed while the game appends, unlike the last
	 * write time, so a marker from before midnight still fits the same file after midnight.
	 */
	public static Instant start(Path log) {
		try {
			BasicFileAttributes attributes = Files.readAttributes(log, BasicFileAttributes.class);
			FileTime time = attributes.creationTime();

			if (time == null || time.toMillis() <= 0L) {
				time = attributes.lastModifiedTime();
			}

			return time.toInstant();
		} catch (IOException | RuntimeException exception) {
			return Instant.now();
		}
	}

	/** The log's session date, from its fixed creation time. */
	public static LocalDate day(Path log) {
		return start(log).atZone(ZoneId.systemDefault()).toLocalDate();
	}

	/**
	 * Epoch millis for a log line. A line after midnight has a smaller time than the session start,
	 * so it is moved to the next day. This keeps the claim on the day it happened and lets the ledger
	 * reject an offer that was listed after the claim.
	 */
	public static long claimInstant(LocalDate sessionDay, LocalTime time, Instant sessionStart) {
		ZonedDateTime candidate = sessionDay.atTime(time).atZone(ZoneId.systemDefault());

		if (candidate.toInstant().isBefore(sessionStart)) {
			candidate = candidate.plusDays(1);
		}

		return candidate.toInstant().toEpochMilli();
	}

	/**
	 * A stable marker for one log line. The line number keeps two identical claims apart; the day
	 * keeps a new session from reusing an older marker by accident.
	 */
	public static String fingerprint(LocalDate day, int line, String raw) {
		long hash = 1125899906842597L;
		String text = day + "\t" + line + "\t" + raw;

		for (int index = 0; index < text.length(); index++) {
			hash = 31L * hash + text.charAt(index);
		}

		return Long.toHexString(hash);
	}

	/** A claim the live tracker already applied, used to stop a replay from counting it again. */
	public record LiveClaim(LocalDate day, LocalTime time, String key, int units, double coins) {
	}

	/**
	 * The live claim that matches one log line, or null. The caller removes the returned marker after
	 * a skip, so one live claim cannot hide a second identical log line.
	 */
	public static LiveClaim matchingLive(List<LiveClaim> live, LocalDate day, LocalTime time,
			String key, int units, double coins, long windowSeconds) {
		for (LiveClaim claim : live) {
			if (!claim.day().equals(day) || claim.units() != units
					|| !claim.key().equals(key)) {
				continue;
			}

			if (Math.abs(claim.coins() - coins) > 1.5) {
				continue;
			}

			long seconds = Math.abs(claim.time().toSecondOfDay() - time.toSecondOfDay());

			if (seconds <= windowSeconds) {
				return claim;
			}
		}

		return null;
	}

	/** True when one live claim matches this log line. */
	public static boolean countedLive(List<LiveClaim> live, LocalDate day, LocalTime time,
			String key, int units, double coins, long windowSeconds) {
		return matchingLive(live, day, time, key, units, coins, windowSeconds) != null;
	}

	private static LocalTime time(String line) {
		Matcher matcher = TIME.matcher(line);

		if (!matcher.find()) {
			return LocalTime.MIDNIGHT;
		}

		try {
			return LocalTime.parse(matcher.group(1));
		} catch (DateTimeParseException exception) {
			return LocalTime.MIDNIGHT;
		}
	}
}
