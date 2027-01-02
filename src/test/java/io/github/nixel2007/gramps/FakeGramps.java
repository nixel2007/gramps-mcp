package io.github.nixel2007.gramps;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.springframework.core.io.ClassPathResource;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Gramps Web with one account. It answers with what a real Gramps Web 3.27 with the
 * example tree has answered.
 */
public final class FakeGramps {

	public static final String USERNAME = "tester";

	public static final String PASSWORD = "tester-password";

	private final HttpServer server;

	private final Map<String, Answer> answers = new ConcurrentHashMap<>();

	private final List<String> requests = new CopyOnWriteArrayList<>();

	private volatile int passwordChanges;

	private volatile int refusalsLeft;

	private volatile int accessTokens;

	private volatile boolean newKey;

	public FakeGramps() {
		try {
			this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		this.server.createContext("/api/token/refresh/", this::refresh);
		this.server.createContext("/api/token/", this::signIn);
		this.server.createContext("/api/", this::read);
		this.server.start();
	}

	public String url() {
		return "http://localhost:" + this.server.getAddress().getPort();
	}

	/**
	 * @param path the path with the query parameters that matter, for example
	 * {@code /people/?gramps_id=I0044}
	 */
	public void answer(String path, String resource) {
		answer(path, resource, 1);
	}

	public void answer(String path, String resource, int total) {
		this.answers.put(path, new Answer(content(resource), total));
	}

	/**
	 * Gramps Web then refuses the refresh tokens it has issued before. The new password is
	 * the same here to keep the tests short.
	 */
	public void changePassword() {
		this.passwordChanges++;
	}

	/**
	 * For example because Gramps Web was installed anew. It does not know the tokens signed
	 * with the old key and answers differently than to those it has revoked.
	 */
	public void changeKey() {
		changePassword();
		endAccessTokens();
		this.newKey = true;
	}

	private String refreshToken() {
		return "refresh-token-" + this.passwordChanges;
	}

	/**
	 * Earlier than expected, for example because the clocks differ.
	 */
	public void endAccessTokens() {
		this.accessTokens++;
	}

	/**
	 * Gramps Web gives out no more than one token a second.
	 */
	public void refuseNextTokens(int count) {
		this.refusalsLeft = count;
	}

	public List<String> requests() {
		return this.requests;
	}

	public void reset() {
		this.newKey = false;
		this.refusalsLeft = 0;
		this.answers.clear();
		this.requests.clear();
	}

	private void signIn(HttpExchange exchange) throws IOException {
		String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		if (isTooOften(exchange)) {
			return;
		}
		if (!USERNAME.equals(JsonPath.read(body, "$.username")) || !PASSWORD.equals(JsonPath.read(body, "$.password"))) {
			send(exchange, 403, """
					{"error": {"code": 403, "message": "Invalid username or password", "type": "invalid_credentials"}}
					""");
			return;
		}
		send(exchange, 200,
				"{\"access_token\": \"" + nextAccessToken() + "\", \"refresh_token\": \"" + refreshToken() + "\"}");
	}

	private void refresh(HttpExchange exchange) throws IOException {
		this.requests.add("/token/refresh/");
		if (isTooOften(exchange)) {
			return;
		}
		if (!("Bearer " + refreshToken()).equals(authorization(exchange))) {
			refuse(exchange, 403, "{\"error\": {\"code\": 403, \"message\": \"Token has been revoked\"}}");
			return;
		}
		send(exchange, 200, "{\"access_token\": \"" + nextAccessToken() + "\"}");
	}

	private void read(HttpExchange exchange) throws IOException {
		String uri = exchange.getRequestURI().getPath().substring("/api".length()) + "?"
				+ exchange.getRequestURI().getQuery();
		this.requests.add(uri);
		if (!("Bearer access-token-" + this.accessTokens).equals(authorization(exchange))) {
			refuse(exchange, 401, "{\"error\": {\"code\": 401, \"message\": \"Token has expired\"}}");
			return;
		}
		Answer answer = this.answers.entrySet()
			.stream()
			.filter((entry) -> matches(entry.getKey(), uri))
			.map(Map.Entry::getValue)
			.findFirst()
			.orElse(null);
		if (answer == null) {
			send(exchange, 404, "{\"code\": 404, \"status\": \"Not Found\"}");
			return;
		}
		exchange.getResponseHeaders().add("X-Total-Count", String.valueOf(answer.total()));
		send(exchange, 200, answer.body());
	}

	private static boolean matches(String expected, String actual) {
		var wanted = UriComponentsBuilder.fromUriString(expected).build();
		var got = UriComponentsBuilder.fromUriString(actual).build();
		return wanted.getPath().equals(got.getPath()) && wanted.getQueryParams()
			.entrySet()
			.stream()
			.allMatch((parameter) -> parameter.getValue().equals(got.getQueryParams().get(parameter.getKey())));
	}

	private boolean isTooOften(HttpExchange exchange) throws IOException {
		if (this.refusalsLeft == 0) {
			return false;
		}
		this.refusalsLeft--;
		send(exchange, 429, "{\"error\": {\"code\": 429, \"message\": \"1 per 1 second\"}}");
		return true;
	}

	private String nextAccessToken() {
		this.accessTokens++;
		return "access-token-" + this.accessTokens;
	}

	private static String authorization(HttpExchange exchange) {
		return exchange.getRequestHeaders().getFirst("Authorization");
	}

	private void refuse(HttpExchange exchange, int status, String body) throws IOException {
		if (this.newKey) {
			send(exchange, 422, "{\"message\": \"Signature verification failed\"}");
			return;
		}
		send(exchange, status, body);
	}

	private static void send(HttpExchange exchange, int status, String body) throws IOException {
		byte[] content = body.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().add("Content-Type", "application/json");
		exchange.sendResponseHeaders(status, content.length);
		exchange.getResponseBody().write(content);
		exchange.close();
	}

	private static String content(String resource) {
		try {
			return new ClassPathResource("gramps/" + resource).getContentAsString(StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private record Answer(String body, int total) {
	}

}
