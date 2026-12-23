package io.github.watsonjph.vibecraft.daemon.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ConfigTest {
	@TempDir
	Path dir;

	@Test
	void stateDirectoryCanBeMoved() {
		String before = System.getProperty(StatePaths.HOME_PROPERTY);
		System.setProperty(StatePaths.HOME_PROPERTY, dir.toString());
		try {
			assertEquals(dir.toAbsolutePath().resolve("projects/p1/goals/g1/events.jsonl"),
					StatePaths.resolve().events("p1", "g1"));
		} finally {
			if (before == null) System.clearProperty(StatePaths.HOME_PROPERTY);
			else System.setProperty(StatePaths.HOME_PROPERTY, before);
		}
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "..", "../x", "a/b", "a\\b", "C:", "."})
	void idsCannotLeaveTheStateDirectory(String id) {
		StatePaths paths = new StatePaths(dir);

		assertThrows(IllegalArgumentException.class, () -> paths.events("p1", id));
		assertThrows(IllegalArgumentException.class, () -> paths.worktree(id, "t1"));
		assertThrows(IllegalArgumentException.class, () -> paths.agent(id));
	}

	@Test
	void tokenIsCreatedOnceAndOnlyTheOwnerCanReadIt() throws IOException {
		Path file = dir.resolve("state/token");

		String token = Token.loadOrCreate(file);

		assertTrue(token.matches("[0-9a-f]{64}"));
		assertEquals(token, Token.loadOrCreate(file));
		assertNotEquals(token, Token.loadOrCreate(dir.resolve("other/token")));
		AclFileAttributeView acl = Files.getFileAttributeView(file, AclFileAttributeView.class);
		if (acl != null) {
			assertEquals(1, acl.getAcl().size(), () -> "readable by others");
			String owner = acl.getAcl().getFirst().principal().getName();
			assertTrue(owner.endsWith("\\" + System.getProperty("user.name")), owner);
		} else {
			assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
		}
	}

	@Test
	void tokenIsNotWrittenWhereItCannotBeProtected() throws IOException {
		// A zip file system has neither POSIX permissions nor ACLs, like a FAT drive.
		try (FileSystem zip = FileSystems.newFileSystem(dir.resolve("state.zip"), Map.of("create", "true"))) {
			Path state = zip.getPath("/state");

			IOException error = assertThrows(IOException.class, () -> Token.loadOrCreate(state.resolve("token")));

			assertTrue(error.getMessage().contains("cannot be restricted"), error::toString);
			try (Stream<Path> files = Files.list(state)) {
				assertEquals(0, files.count());
			}
		}
	}

	@Test
	void damagedTokenIsReported() throws IOException {
		Path file = Files.writeString(dir.resolve("token"), "");

		assertThrows(IOException.class, () -> Token.loadOrCreate(file));
	}

	@Test
	void missingFileAndMissingKeysGiveDefaults() throws IOException {
		assertEquals(Config.DEFAULTS, Config.load(dir.resolve("config.json")));
		assertEquals(new Config("/opt/claude", Config.DEFAULTS.maxEventLineBytes()),
				Config.load(Files.writeString(dir.resolve("partial.json"), "{\"claudeCommand\":\"/opt/claude\"}")));
	}

	@Test
	void saveKeepsUnknownKeys() throws IOException {
		Path file = Files.writeString(dir.resolve("config.json"),
				"{\"budgets\":{\"daily\":5},\"claudeCommand\":\"old\"}");
		Config config = new Config("C:\\Program Files\\claude.cmd", 1000);

		config.save(file);

		assertEquals(config, Config.load(file));
		JsonObject saved = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		assertEquals(5, saved.getAsJsonObject("budgets").get("daily").getAsInt());
	}

	@ParameterizedTest
	@ValueSource(strings = {"{oops", "[]", "{\"maxEventLineBytes\":0}", "{\"maxEventLineBytes\":\"big\"}",
			"{\"claudeCommand\":{}}"})
	void badFileIsReportedAndLeftAlone(String content) throws IOException {
		Path file = Files.writeString(dir.resolve("config.json"), content);

		assertThrows(IOException.class, () -> Config.load(file));
		assertEquals(content, Files.readString(file));
	}
}
