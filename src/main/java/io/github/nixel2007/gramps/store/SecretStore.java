package io.github.nixel2007.gramps.store;

import java.util.Optional;

/**
 * Server secrets that must survive a restart.
 */
public interface SecretStore {

	Optional<String> find(String name);

	void save(String name, String value);

	/**
	 * Deletes the secret only if it still has this value.
	 * @return whether it was deleted
	 */
	boolean delete(String name, String value);

}
