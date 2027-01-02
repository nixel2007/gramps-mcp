package io.github.nixel2007.gramps.api;

import java.time.Instant;
import java.util.List;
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
		ResponseEntity<List<Change>> answer = this.account
			.ask((authorization) -> this.api.changesOf(authorization, kind, handle, page, pageSize));
		return new Page(total(answer),
				answer.getBody()
					.stream()
					.map((change) -> new Edit(change.transactionId(), time(change.timestamp()), user(change.connection()),
							null, 1, List.of(change.toRecordChange())))
					.toList());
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
