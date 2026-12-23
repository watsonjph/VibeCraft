package io.github.watsonjph.vibecraft.daemon.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * The settings in config.json.
 *
 * @param claudeCommand path of the Claude Code CLI, or null to find it on the PATH
 */
public record Config(String claudeCommand, int maxEventLineBytes) {
	public static final Config DEFAULTS = new Config(null, 64 * 1024);

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	/** Missing file or keys give the defaults. A file that cannot be understood is an error. */
	public static Config load(Path file) throws IOException {
		JsonObject json = read(file);
		try {
			JsonElement command = json.get("claudeCommand");
			JsonElement max = json.get("maxEventLineBytes");
			Config config = new Config(
					command == null || command.isJsonNull() ? DEFAULTS.claudeCommand : command.getAsString(),
					max == null ? DEFAULTS.maxEventLineBytes : max.getAsBigDecimal().intValueExact());
			if (config.maxEventLineBytes < 1) throw new IllegalArgumentException();
			return config;
		} catch (RuntimeException e) {
			throw new IOException(file + ": claudeCommand must be text and maxEventLineBytes a whole number above 0", e);
		}
	}

	/** Keys in the file that this version does not know are kept. */
	public void save(Path file) throws IOException {
		JsonObject json = read(file);
		if (claudeCommand == null) json.remove("claudeCommand");
		else json.addProperty("claudeCommand", claudeCommand);
		json.addProperty("maxEventLineBytes", maxEventLineBytes);

		Files.createDirectories(file.getParent());
		Path temp = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(temp, GSON.toJson(json));
		Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE);
	}

	private static JsonObject read(Path file) throws IOException {
		if (!Files.exists(file)) return new JsonObject();
		try {
			return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		} catch (RuntimeException e) {
			throw new IOException(file + " is not a valid JSON object", e);
		}
	}
}
