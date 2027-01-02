package io.github.nixel2007.gramps.api;

import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;

/**
 * Any piece of a {@link Draft}.
 */
@JsonInclude(Include.NON_NULL)
public abstract class DraftPart {

	/**
	 * What Gramps Web has sent and this server does not know. It goes back as it came.
	 */
	@JsonAnySetter
	@JsonAnyGetter
	@JsonInclude(content = Include.ALWAYS)
	public Map<String, Object> other = new LinkedHashMap<>();

}
