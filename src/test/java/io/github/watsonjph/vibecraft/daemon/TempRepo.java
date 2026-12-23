package io.github.watsonjph.vibecraft.daemon;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** A throwaway git repository with one commit. Every git test uses one of these. */
public record TempRepo(Path dir) {
	public static TempRepo create(Path dir) throws IOException, InterruptedException {
		Files.createDirectories(dir);
		TempRepo repo = new TempRepo(dir);
		repo.git("init", "-q", "-b", "main");
		repo.git("config", "user.name", "Test");
		repo.git("config", "user.email", "test@example.invalid");
		Files.writeString(dir.resolve("README.md"), "hello\n");
		repo.git("add", "README.md");
		repo.git("commit", "-q", "-m", "Initial commit");
		return repo;
	}

	/** Runs git in the repository and returns its output without the trailing newline. */
	public String git(String... args) throws IOException, InterruptedException {
		List<String> command = new ArrayList<>(List.of("git"));
		command.addAll(List.of(args));
		ProcessBuilder builder = new ProcessBuilder(command).directory(dir.toFile()).redirectErrorStream(true);
		// A git hook sets GIT_DIR, which would point these commands at the real repository.
		builder.environment().keySet().removeIf(name -> name.startsWith("GIT_"));
		// The developer's own settings (commit signing, hooks) must not affect tests.
		builder.environment().put("GIT_CONFIG_NOSYSTEM", "1");
		builder.environment().put("GIT_CONFIG_GLOBAL", dir.resolve(".git/no-global-config").toString());
		Process process = builder.start();
		process.getOutputStream().close();
		String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).stripTrailing();
		if (process.waitFor() != 0) throw new IOException(String.join(" ", command) + " failed: " + output);
		return output;
	}
}
