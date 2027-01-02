package io.github.nixel2007.gramps.tools;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DownloadMediaTests extends LiveToolsTest {

	@Test
	void fileIsDownloadedByLinkOnce() throws Exception {
		byte[] sound = ("sound " + System.nanoTime()).getBytes(StandardCharsets.UTF_8);
		String file = upload(MediaType.valueOf("audio/mpeg"), sound);

		DocumentContext link = change("create_download_link", "{\"media\": \"" + file + "\"}");
		String address = link.read("$.address");
		MockHttpServletResponse answer = this.mvc.perform(get(address))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse();

		// curl does not overwrite what has remained of a broken download
		assertThat(link.<String>read("$.command")).contains(address).contains("--remove-on-error");
		assertThat(answer.getContentAsByteArray()).isEqualTo(sound);
		assertThat(answer.getContentType()).isEqualTo("audio/mpeg");
		assertThat(answer.getHeader(HttpHeaders.CONTENT_LENGTH)).isEqualTo(String.valueOf(sound.length));
		assertThat(answer.getHeader(HttpHeaders.CONTENT_DISPOSITION)).startsWith("attachment").contains("filename");
		this.mvc.perform(get(address)).andExpect(status().isNotFound());
	}

	/**
	 * Chats and mail programs look at links before the person does.
	 */
	@Test
	void lookingAtLinkDoesNotSpendIt() throws Exception {
		String file = upload(MediaType.IMAGE_PNG, ("scan " + System.nanoTime()).getBytes(StandardCharsets.UTF_8));
		String address = change("create_download_link", "{\"media\": \"" + file + "\"}").read("$.address");

		this.mvc.perform(head(address)).andExpect(status().isMethodNotAllowed());

		this.mvc.perform(get(address)).andExpect(status().isOk());
	}

	@Test
	void linkIsOnlyForMediaInTheTree() throws Exception {
		assertThat(error("create_download_link", "{\"media\": \"O999999\"}")).contains("O999999");
		assertThat(error("create_download_link", "{\"media\": \"I0044\"}")).contains("I0044");
		this.mvc.perform(get("/download/unknown"))
			.andExpect(status().isNotFound())
			.andExpect(content().string(containsString("expired")));
	}

	/**
	 * After a move to another computer a tree may have records without files.
	 */
	@Test
	void missingFileIsNotAnEmptyOne() throws Exception {
		String name = "missing-" + System.nanoTime();
		gramps().post()
			.uri("/objects/")
			.contentType(MediaType.APPLICATION_JSON)
			.body(List.of(Map.of("_class", "Media", "gramps_id", name, "path", name + ".jpg", "mime", "image/jpeg",
					"desc", "Lost")))
			.retrieve()
			.toBodilessEntity();
		String address = change("create_download_link", "{\"media\": \"" + name + " Lost\"}").read("$.address");

		for (int i = 0; i < 2; i++) {
			this.mvc.perform(get(address))
				.andExpect(status().isBadGateway())
				.andExpect(content().string(containsString("does not have the file")));
		}
	}

	@Test
	void linkForUploadGivesNothing() throws Exception {
		String address = change("create_upload_link", "{\"description\": \"Скан\"}").read("$.address");

		this.mvc.perform(get(address.replace("/upload/", "/download/"))).andExpect(status().isNotFound());
	}

	@Test
	void agentKnowsWhichToolToTake() throws Exception {
		DocumentContext tools = JsonPath.parse(listTools(this.token).andReturn().getResponse().getContentAsString());

		assertThat(description(tools, "view_media")).contains("create_download_link").contains("JPEG2000");
		assertThat(description(tools, "create_download_link")).contains("view_media").contains("shell");
	}

	private static String description(DocumentContext tools, String name) {
		List<Map<String, Object>> found = tools.read("$.result.tools[?(@.name == '" + name + "')]");
		assertThat(found).as(name).hasSize(1);
		return (String) found.getFirst().get("description");
	}

	private String upload(MediaType type, byte[] file) throws Exception {
		String address = change("create_upload_link", "{\"description\": \"Скан\"}").read("$.address");
		String answer = this.mvc.perform(put(address).contentType(type).content(file))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString(StandardCharsets.UTF_8);
		return JsonPath.read(answer, "$.record");
	}

}
