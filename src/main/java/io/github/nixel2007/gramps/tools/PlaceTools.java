package io.github.nixel2007.gramps.tools;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import io.github.nixel2007.gramps.api.Draft;
import io.github.nixel2007.gramps.api.RecordType;
import io.github.nixel2007.gramps.edit.ChangeView;
import io.github.nixel2007.gramps.edit.DateText;
import io.github.nixel2007.gramps.edit.Kinds;
import io.github.nixel2007.gramps.edit.TreeEditor;
import org.jspecify.annotations.Nullable;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
class PlaceTools {

	private static final String TYPE = "Country, State, County, Region, District, City, Town, Village, Hamlet, "
			+ "Parish, Building or another kind that the tree has";

	private static final String WITHIN = "Larger places right around it, one for each time if the borders changed. "
			+ "Create them first";

	private final TreeEditor editor;

	PlaceTools(TreeEditor editor) {
		this.editor = editor;
	}

	record Within(@JsonPropertyDescription("ID and name of the larger place, e.g. P0957 USA") String place,
			@Nullable @JsonPropertyDescription("When the place was in it, if not always. A date "
					+ DateText.FORMAT) String date) {
	}

	@McpTool(generateOutputSchema = true, name = "create_place", title = "Create a place",
			description = "Creates a place. Look for it with search_tree first: a place is one record, however many "
					+ "events happened there.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = false,
					idempotentHint = false, openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView createPlace(
			@McpToolParam(description = "Only its own name, without the larger places around it",
					required = true) String name,
			@McpToolParam(description = TYPE, required = true) String type,
			@McpToolParam(description = WITHIN, required = false) List<Within> within,
			@McpToolParam(description = "Latitude, e.g. 52.9288", required = false) String latitude,
			@McpToolParam(description = "Longitude, e.g. 45.1641", required = false) String longitude) {
		Kinds kinds = this.editor.kinds();
		Draft.Place place = TreeEditor.draft(RecordType.PLACE, new Draft.Place());
		place.name = new Draft.PlaceName();
		place.name.value = name.strip();
		place.placeType = kinds.of("place_types", type);
		place.placerefList = around(within);
		place.lat = latitude;
		place.longitude = longitude;
		return this.editor.create(RecordType.PLACE, List.of(place), kinds, List.of(), (draft, handle) -> {
		});
	}

	@McpTool(generateOutputSchema = true, name = "edit_place", title = "Edit a place",
			description = "Changes a place for all events that happened there. What is left out stays as it is.",
			annotations = @McpTool.McpAnnotations(readOnlyHint = false, destructiveHint = true, idempotentHint = true,
					openWorldHint = false),
			metaProvider = ChangeCard.ToolMeta.class)
	ChangeView editPlace(
			@McpToolParam(description = "ID and name of the place, e.g. P0001 WV, USA", required = true) String place,
			@McpToolParam(description = "New name", required = false) String name,
			@McpToolParam(description = "New kind: " + TYPE, required = false) String type,
			@McpToolParam(description = WITHIN + ". Replaces the whole list that get_record shows in within",
					required = false) List<Within> within,
			@McpToolParam(description = "New latitude. An empty text clears it", required = false) String latitude,
			@McpToolParam(description = "New longitude. An empty text clears it", required = false) String longitude) {
		Kinds kinds = this.editor.kinds();
		List<Draft.PlaceRef> around = (within != null) ? around(within) : null;
		return this.editor.change(this.editor.find(place, RecordType.PLACE), Draft.Place.class, kinds, (draft) -> {
			if (StringUtils.hasText(name)) {
				draft.name.value = name.strip();
			}
			if (StringUtils.hasText(type)) {
				draft.placeType = kinds.of("place_types", type);
			}
			draft.placerefList = (around != null) ? around : draft.placerefList;
			draft.lat = (latitude != null) ? latitude : draft.lat;
			draft.longitude = (longitude != null) ? longitude : draft.longitude;
		});
	}

	private List<Draft.PlaceRef> around(List<Within> within) {
		List<Draft.PlaceRef> places = new ArrayList<>();
		for (Within one : (within != null) ? within : List.<Within>of()) {
			Draft.PlaceRef ref = new Draft.PlaceRef();
			ref.ref = this.editor.find(one.place(), RecordType.PLACE).handle();
			ref.date = DateText.parse((one.date() != null) ? one.date() : "");
			places.add(ref);
		}
		return places;
	}

}
