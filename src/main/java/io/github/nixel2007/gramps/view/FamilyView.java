package io.github.nixel2007.gramps.view;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import io.github.nixel2007.gramps.view.PersonView.EventView;
import io.github.nixel2007.gramps.view.PersonView.NoteView;
import io.github.nixel2007.gramps.view.PersonView.Relative;
import org.jspecify.annotations.Nullable;

@JsonInclude(Include.NON_NULL)
public record FamilyView(String family, @Nullable String relationship, @Nullable Relative father,
		@Nullable Relative mother, @Nullable List<Relative> children, @Nullable List<EventView> events,
		@Nullable List<String> sources, @Nullable List<NoteView> notes, @Nullable List<String> media,
		@Nullable List<String> attributes) {
}
