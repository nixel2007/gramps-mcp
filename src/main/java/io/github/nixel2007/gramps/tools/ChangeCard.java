package io.github.nixel2007.gramps.tools;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.springframework.ai.mcp.annotation.McpResource;
import org.springframework.ai.mcp.annotation.context.MetaProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * The card in which a client shows an edit to the person: what was and what is. It asks for
 * nothing, because the edit is already made. Clients without support for MCP Apps show the
 * answer of the tool as usual.
 */
@Component
@ConditionalOnBooleanProperty("app.cards")
class ChangeCard {

	private static final String URI = "ui://gramps/change";

	@McpResource(uri = URI, name = "change-card", title = "Change card",
			description = "Shows the person what an edit has changed", mimeType = "text/html;profile=mcp-app",
			metaProvider = CardMeta.class)
	String html() throws IOException {
		return new ClassPathResource("change-card.html").getContentAsString(StandardCharsets.UTF_8);
	}

	/**
	 * Binds a tool to the card.
	 */
	public static class ToolMeta implements MetaProvider {

		@Override
		public Map<String, Object> getMeta() {
			// Older clients know only the second one
			return Map.of("ui", Map.of("resourceUri", URI), "ui/resourceUri", URI);
		}

	}

	public static class CardMeta implements MetaProvider {

		@Override
		public Map<String, Object> getMeta() {
			return Map.of("ui", Map.of("prefersBorder", true));
		}

	}

}
