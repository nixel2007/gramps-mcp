package io.github.nixel2007.gramps.api;

import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

@HttpExchange("/api")
interface GrampsApi {

	/**
	 * @return one record; 404 if there is none
	 */
	@GetExchange("/{collection}/?profile=all&extend=all&backlinks=1")
	List<Gramps.Entry> byId(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@PathVariable String collection, @RequestParam("gramps_id") String grampsId);

	/**
	 * @return the same without the records around it
	 */
	@GetExchange("/{collection}/?profile=self")
	List<Gramps.Entry> briefly(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@PathVariable String collection, @RequestParam("gramps_id") String grampsId);

	@GetExchange("/{collection}/?profile=self")
	List<Gramps.Entry> byHandles(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@PathVariable String collection, @RequestParam String handles);

	/**
	 * @param type null for all
	 */
	@GetExchange("/search/?profile=self")
	ResponseEntity<List<Gramps.Found>> search(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@RequestParam String query, @RequestParam(required = false) String type, @RequestParam int page,
			@RequestParam int pagesize);

}
