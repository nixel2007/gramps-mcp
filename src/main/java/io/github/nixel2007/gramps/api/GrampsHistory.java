package io.github.nixel2007.gramps.api;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import io.github.nixel2007.gramps.account.CurrentAccount;
import io.github.nixel2007.gramps.api.GrampsHistoryApi.Change;
import io.github.nixel2007.gramps.api.GrampsHistoryApi.Connection;
import io.github.nixel2007.gramps.api.GrampsHistoryApi.Transaction;

import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;

/**
 * Reads what has been done with the tree and undoes it.
 */
public class GrampsHistory {

	/**
	 * An import may change the whole tree at once. That is too much to read or to send.
	 */
	public static final int MAX_RECORDS = 200;

	private static final int MAX_ATTEMPTS = 3;

	private final GrampsHistoryApi api;

	private final CurrentAccount account;

	GrampsHistory(GrampsHistoryApi api, CurrentAccount account) {
		this.api = api;
		this.account = account;
	}

	/**
	 * @param number the ID of the transaction
	 * @param user null if Gramps Web does not know who it was
	 * @param what what Gramps calls the edit; null if it is not known
	 * @param size how many times records were saved in it
	 * @param records null if they were not read
	 */
	public record Edit(int number, Instant time, String user, String what, int size, List<RecordChange> records) {
	}

	public record Page(int total, List<Edit> edits) {
	}

	/**
	 * @return edits of the whole tree, the latest first, without the records
	 */
	public Page edits(int page, int pageSize) {
		ResponseEntity<List<Transaction>> answer = this.account
			.ask((authorization) -> this.api.transactions(authorization, page, pageSize));
		return new Page(total(answer), answer.getBody().stream().map((one) -> edit(one, false)).toList());
	}

	/**
	 * @return edits of one record, the latest first, with this record only
	 */
	public Page edits(String kind, String handle, int page, int pageSize) {
		return edits(kind, handle, page, pageSize, MAX_ATTEMPTS);
	}

	private Page edits(String kind, String handle, int page, int pageSize, int attempts) {
		// Gramps Web counts how many times the record was saved, perhaps several times in an edit
		List<Integer> saves = numbers(changes(kind, handle, 1, Integer.MAX_VALUE, false));
		List<Integer> numbers = saves.stream().filter(Objects::nonNull).distinct().toList();
		List<Integer> wanted = numbers.stream().skip((page - 1L) * pageSize).limit(pageSize).toList();
		if (wanted.isEmpty()) {
			return new Page(numbers.size(), List.of());
		}
		int from = saves.indexOf(wanted.getFirst());
		int to = saves.lastIndexOf(wanted.getLast());
		// The smallest page that has all these saves
		int size = to - from + 1;
		while (from / size != to / size) {
			size++;
		}
		int start = from - from % size;
		List<Change> changes = changes(kind, handle, from / size + 1, size, true);
		if (attempts > 1 && !numbers(changes).equals(saves.stream().skip(start).limit(size).toList())) {
			// Somebody has just edited the record, and everything has moved
			return edits(kind, handle, page, pageSize, attempts - 1);
		}
		Map<Integer, List<Change>> edits = new LinkedHashMap<>();
		changes.stream()
			.filter((change) -> wanted.contains(change.transactionId()))
			.forEach((change) -> edits.computeIfAbsent(change.transactionId(), (key) -> new ArrayList<>()).add(change));
		return new Page(numbers.size(), edits.values().stream().map(GrampsHistory::ofOneRecord).toList());
	}

	/**
	 * @return the latest edit of a record, with this record only; empty if the history does
	 * not know the record
	 */
	public Optional<Edit> lastEdit(String kind, String handle) {
		return edits(kind, handle, 1, 1).edits().stream().findFirst();
	}

	/**
	 * @return to which edits the changes belong; null for none
	 */
	private static List<Integer> numbers(List<Change> changes) {
		return changes.stream().map(Change::transactionId).toList();
	}

	/**
	 * @return how a record was saved, the latest first
	 */
	private List<Change> changes(String kind, String handle, int page, int pageSize, boolean content) {
		return this.account
			.ask((authorization) -> this.api.changesOf(authorization, kind, handle, page, pageSize, content, content));
	}

	/**
	 * @param changes of the same record in the same edit, the latest first
	 */
	private static Edit ofOneRecord(List<Change> changes) {
		Change last = changes.getFirst();
		return new Edit(last.transactionId(), time(last.timestamp()), user(last.connection()), null, changes.size(),
				RecordChange.merged(changes.reversed().stream().map(Change::toRecordChange).toList()));
	}

	/**
	 * @return the edit with its records, or without them if there are too many; empty if
	 * there is no such edit
	 */
	public Optional<Edit> edit(int number) {
		try {
			Edit edit = edit(transaction(number, false), false);
			return Optional.of((edit.size() <= MAX_RECORDS) ? edit(transaction(number, true), true) : edit);
		}
		catch (HttpClientErrorException.NotFound ex) {
			return Optional.empty();
		}
	}

	/**
	 * @return what it has changed; empty if somebody has changed the same records since the
	 * edit, then nothing is undone
	 */
	public Optional<List<RecordChange>> undo(int number) {
		List<GrampsHistoryApi.Done> changes = transaction(number, true).changes()
			.stream()
			.filter(Change::isRecord)
			.map(Change::toDone)
			.toList();
		try {
			return Optional.of(this.account
				.ask((authorization) -> this.api.undo(authorization, "Undo edit " + number, changes))
				.stream()
				.map(GrampsEditApi.Saved::toChange)
				.toList());
		}
		catch (HttpClientErrorException.BadRequest ex) {
			if (ex.getResponseBodyAsString().contains("Object has changed")) {
				return Optional.empty();
			}
			throw ex;
		}
	}

	private Transaction transaction(int number, boolean content) {
		return this.account.ask((authorization) -> this.api.transaction(authorization, number, content, content));
	}

	private static Edit edit(Transaction transaction, boolean content) {
		List<Change> changes = transaction.changes().stream().filter(Change::isRecord).toList();
		return new Edit(transaction.id(), time(transaction.timestamp()), user(transaction.connection()),
				transaction.description(), changes.size(),
				content ? RecordChange.merged(changes.stream().map(Change::toRecordChange).toList()) : null);
	}

	private static Instant time(double timestamp) {
		return Instant.ofEpochSecond((long) timestamp);
	}

	private static String user(Connection connection) {
		return (connection != null && connection.user() != null) ? connection.user().name() : null;
	}

	private static int total(ResponseEntity<?> answer) {
		return Integer.parseInt(answer.getHeaders().getFirst("X-Total-Count"));
	}

}
