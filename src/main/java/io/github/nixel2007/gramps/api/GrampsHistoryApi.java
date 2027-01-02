package io.github.nixel2007.gramps.api;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonProperty;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

/**
 * Gramps Web keeps every edit as a transaction with the records before and after it.
 */
@HttpExchange("/api/transactions")
interface GrampsHistoryApi {

	@GetExchange("/history/?sort=-id")
	ResponseEntity<List<Transaction>> transactions(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@RequestParam int page, @RequestParam int pagesize);

	/**
	 * @param kind the class of the record in Gramps, for example Person
	 * @param content whether to send the record before and after the changes
	 */
	@GetExchange("/history/objects/{kind}/{handle}?sort=-id")
	List<Change> changesOf(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization, @PathVariable String kind,
			@PathVariable String handle, @RequestParam int page, @RequestParam int pagesize,
			@RequestParam("old") boolean content, @RequestParam("new") boolean sameContent);

	/**
	 * @param content whether to send the records before and after the edit
	 */
	@GetExchange("/history/{id}")
	Transaction transaction(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization, @PathVariable int id,
			@RequestParam("old") boolean content, @RequestParam("new") boolean sameContent);

	/**
	 * Turns the changes back in one new transaction. Gramps Web has an address that does it
	 * by the number, but there the work may go on in the background and its result is not
	 * told.
	 */
	@PostExchange("/?undo=1")
	List<GrampsEditApi.Saved> undo(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@RequestParam String message, @RequestBody List<Done> changes);

	/**
	 * @param description what Gramps calls the edit, for example Edit Person
	 * @param timestamp in seconds
	 */
	record Transaction(int id, Connection connection, String description, double timestamp, List<Change> changes) {
	}

	record Connection(User user) {
	}

	record User(String name) {
	}

	/**
	 * @param objClass a number instead of a name means a link between records, not a record
	 * @param transType 0 for a new record, 1 for an edited one, 2 for a deleted one
	 * @param oldData the record before the change, or a list for a link
	 * @param transactionId null inside a transaction, or if the change belongs to none
	 * @param connection null inside a transaction
	 */
	record Change(String objClass, String objHandle, int transType, Object oldData, Object newData,
			Integer transactionId, Connection connection, double timestamp) {

		boolean isRecord() {
			return !this.objClass.isEmpty() && !Character.isDigit(this.objClass.charAt(0));
		}

		RecordChange toRecordChange() {
			return new RecordChange(this.objClass, this.objHandle, fields(this.oldData), fields(this.newData));
		}

		private static Map<String, Object> fields(Object record) {
			Map<String, Object> fields = new LinkedHashMap<>();
			if (record instanceof Map<?, ?> map) {
				map.forEach((field, value) -> fields.put((String) field, value));
			}
			return fields;
		}

		Done toDone() {
			return new Done(List.of("add", "update", "delete").get(this.transType), this.objHandle, this.objClass,
					this.oldData, this.newData);
		}

	}

	record Done(String type, String handle, @JsonProperty("_class") String kind, Object old,
			@JsonProperty("new") Object current) {
	}

}
